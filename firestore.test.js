const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const MERCHANT_UID = "merchant_uid_1";
const CUSTOMER_UID = "customer_uid_2";
const INTRUDER_UID = "intruder_uid_3";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(MERCHANT_UID).get());
  await assertFails(unauthDb.collection("shop_directory").where("discoverable", "==", true).get());
  await assertFails(unauthDb.collection("shared_transactions").where("merchantUid", "==", MERCHANT_UID).get());
});

test("Private user profile, business, ledger_transactions, and immutable audit_logs", async () => {
  const merchantDb = testEnv.authenticatedContext(MERCHANT_UID).firestore();
  const intruderDb = testEnv.authenticatedContext(INTRUDER_UID).firestore();
  const ts = pastDate(10000);

  await assertSucceeds(
    merchantDb.collection("users").doc(MERCHANT_UID).set({
      userId: MERCHANT_UID,
      displayName: "রহিম স্টোর",
      preferredLanguage: "bn",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Cross-user PII read/write rejected
  await assertFails(intruderDb.collection("users").doc(MERCHANT_UID).get());
  await assertFails(
    intruderDb.collection("users").doc(MERCHANT_UID).update({
      displayName: "Hacked",
      updatedAt: pastDate(1000),
    })
  );

  // Ledger transaction create & partial update
  const txRef = merchantDb
    .collection("users")
    .doc(MERCHANT_UID)
    .collection("ledger_transactions")
    .doc("tx_uuid_101");

  await assertSucceeds(
    txRef.set({
      ownerUid: MERCHANT_UID,
      businessId: "biz_1",
      partyId: "party_1",
      txType: "CREDIT_SALE",
      amountPaisa: 150000,
      paidPaisa: 50000,
      duePaisa: 100000,
      txDateEpochMs: Date.now() - 1000,
      note: "চাল ও ডাল বাকি",
      version: 1,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Ghost field & future timestamp rejected
  await assertFails(
    merchantDb
      .collection("users")
      .doc(MERCHANT_UID)
      .collection("ledger_transactions")
      .doc("tx_uuid_ghost")
      .set({
        ownerUid: MERCHANT_UID,
        businessId: "biz_1",
        txType: "CASH_SALE",
        amountPaisa: 1000,
        paidPaisa: 1000,
        duePaisa: 0,
        txDateEpochMs: Date.now(),
        version: 1,
        ghostField: true,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  await assertFails(
    merchantDb
      .collection("users")
      .doc(MERCHANT_UID)
      .collection("ledger_transactions")
      .doc("tx_uuid_future")
      .set({
        ownerUid: MERCHANT_UID,
        businessId: "biz_1",
        txType: "CASH_SALE",
        amountPaisa: 1000,
        paidPaisa: 1000,
        duePaisa: 0,
        txDateEpochMs: Date.now(),
        version: 1,
        createdAt: new Date(Date.now() + 60000),
        updatedAt: ts,
      })
  );

  // Audit log create allowed by owner, update forbidden
  const auditRef = merchantDb
    .collection("users")
    .doc(MERCHANT_UID)
    .collection("audit_logs")
    .doc("log_1");

  await assertSucceeds(
    auditRef.set({
      ownerUid: MERCHANT_UID,
      targetUuid: "tx_uuid_101",
      entityType: "LEDGER_TX",
      action: "CREATE",
      previousSummary: "",
      newSummary: "1500.00 BDT",
      actorUid: MERCHANT_UID,
      occurredAtEpochMs: Date.now(),
      createdAt: ts,
    })
  );

  await assertFails(
    auditRef.update({
      newSummary: "tampered",
    })
  );
});

test("Opt-in shop_directory allows discoverable queries while protecting write ownership", async () => {
  const merchantDb = testEnv.authenticatedContext(MERCHANT_UID).firestore();
  const customerDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const ts = pastDate(10000);

  await assertSucceeds(
    merchantDb.collection("shop_directory").doc("biz_1").set({
      ownerUid: MERCHANT_UID,
      businessId: "biz_1",
      shopName: "বিসমিল্লাহ ভ্যারাইটি স্টোর",
      phoneNormalized: "01711223344",
      address: "মিরপুর ১০, ঢাকা",
      qrToken: "HS_BIZ_1_TOKEN",
      discoverable: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Customer filtered query succeeds
  await assertSucceeds(
    customerDb
      .collection("shop_directory")
      .where("discoverable", "==", true)
      .where("phoneNormalized", "==", "01711223344")
      .get()
  );

  // Unfiltered directory scan fails because rule requires resource.data.discoverable == true
  await assertFails(customerDb.collection("shop_directory").get());

  // Non-owner cannot overwrite shop directory entry
  await assertFails(
    customerDb.collection("shop_directory").doc("biz_1").update({
      shopName: "Hijacked Shop",
      updatedAt: pastDate(500),
    })
  );
});

test("Canonical shared_transactions enforce two-party approval, edit consent, and terminal lock", async () => {
  const merchantDb = testEnv.authenticatedContext(MERCHANT_UID).firestore();
  const customerDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const intruderDb = testEnv.authenticatedContext(INTRUDER_UID).firestore();
  const ts = pastDate(10000);

  const baseTx = {
    merchantUid: MERCHANT_UID,
    merchantBusinessId: "biz_1",
    merchantName: "বিসমিল্লাহ স্টোর",
    customerUid: CUSTOMER_UID,
    customerName: "করিম আহমেদ",
    customerPhone: "01811000222",
    createdByUid: CUSTOMER_UID,
    entryDirection: "CREDIT_PURCHASE",
    amountPaisa: 250000,
    paidPaisa: 50000,
    itemDescription: "সয়াবিন তেল ও আটা",
    note: "মাসের শেষে পরিশোধ",
    txDateEpochMs: Date.now() - 2000,
    status: "PENDING_APPROVAL",
    version: 1,
    createdAt: ts,
    updatedAt: ts,
  };

  // Customer cannot bypass approval by creating directly as APPROVED
  await assertFails(
    customerDb.collection("shared_transactions").doc("shared_bad").set({
      ...baseTx,
      status: "APPROVED",
    })
  );

  // Customer creates PENDING_APPROVAL request
  const txRefCustomer = customerDb.collection("shared_transactions").doc("shared_tx_1");
  const txRefMerchant = merchantDb.collection("shared_transactions").doc("shared_tx_1");
  await assertSucceeds(txRefCustomer.set(baseTx));

  // Intruder cannot read or list
  await assertFails(intruderDb.collection("shared_transactions").doc("shared_tx_1").get());
  await assertFails(intruderDb.collection("shared_transactions").get());

  // Filtered list queries succeed for merchant and customer
  await assertSucceeds(
    merchantDb.collection("shared_transactions").where("merchantUid", "==", MERCHANT_UID).get()
  );
  await assertSucceeds(
    customerDb.collection("shared_transactions").where("customerUid", "==", CUSTOMER_UID).get()
  );

  // Creator (customer) CANNOT self-approve
  await assertFails(
    txRefCustomer.update({
      status: "APPROVED",
      version: 2,
      updatedAt: pastDate(2000),
    })
  );

  // Counterparty (merchant) approves -> APPROVED (version 2)
  await assertSucceeds(
    txRefMerchant.update({
      status: "APPROVED",
      version: 2,
      updatedAt: pastDate(2000),
    })
  );

  // Customer proposes an edit -> EDIT_PENDING (version 3)
  await assertSucceeds(
    txRefCustomer.update({
      status: "EDIT_PENDING",
      editProposedByUid: CUSTOMER_UID,
      proposedAmountPaisa: 300000,
      proposedPaidPaisa: 100000,
      proposedNote: "ভুল অঙ্ক সংশোধন",
      version: 3,
      updatedAt: pastDate(1500),
    })
  );

  // Proposer (customer) CANNOT approve their own edit
  await assertFails(
    txRefCustomer.set({
      ...baseTx,
      amountPaisa: 300000,
      paidPaisa: 100000,
      note: "ভুল অঙ্ক সংশোধন",
      status: "APPROVED",
      version: 4,
      updatedAt: pastDate(1000),
    })
  );

  // Counterparty (merchant) CANNOT accept with mismatched amount
  await assertFails(
    txRefMerchant.set({
      ...baseTx,
      amountPaisa: 999900,
      paidPaisa: 100000,
      note: "ভুল অঙ্ক সংশোধন",
      status: "APPROVED",
      version: 4,
      updatedAt: pastDate(1000),
    })
  );

  // Counterparty (merchant) accepts exact proposed edit -> APPROVED (version 4)
  await assertSucceeds(
    txRefMerchant.set({
      ...baseTx,
      amountPaisa: 300000,
      paidPaisa: 100000,
      note: "ভুল অঙ্ক সংশোধন",
      status: "APPROVED",
      version: 4,
      updatedAt: pastDate(1000),
    })
  );

  // Terminal state lock test: create second request and reject it
  await assertSucceeds(
    customerDb.collection("shared_transactions").doc("shared_tx_2").set(baseTx)
  );
  await assertSucceeds(
    merchantDb.collection("shared_transactions").doc("shared_tx_2").update({
      status: "REJECTED",
      version: 2,
      updatedAt: pastDate(1000),
    })
  );
  // Once REJECTED, cannot transition back to APPROVED
  await assertFails(
    merchantDb.collection("shared_transactions").doc("shared_tx_2").update({
      status: "APPROVED",
      version: 3,
      updatedAt: pastDate(500),
    })
  );
});
