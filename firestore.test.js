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

test("Unauthenticated users and unmatched paths are denied", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const merchantDb = testEnv.authenticatedContext(MERCHANT_UID).firestore();

  await assertFails(unauthDb.collection("users").doc(MERCHANT_UID).get());
  await assertFails(unauthDb.collection("shop_directory").where("discoverable", "==", true).get());
  await assertFails(unauthDb.collection("shared_transactions").where("merchantUid", "==", MERCHANT_UID).get());
  await assertFails(merchantDb.collection("unknown_collection").doc("doc_1").get());
  await assertFails(merchantDb.collection("users").get());
});

test("Private user profile & all 6 subcollections allow flexible owner CRUD and block cross-user access", async () => {
  const merchantDb = testEnv.authenticatedContext(MERCHANT_UID).firestore();
  const intruderDb = testEnv.authenticatedContext(INTRUDER_UID).firestore();
  const ts = pastDate(10000);
  const longText = "অতিরিক্ত বড় বাংলা নোট ".repeat(40); // > 800 chars, previously rejected

  // Owner profile CRUD
  await assertSucceeds(
    merchantDb.collection("users").doc(MERCHANT_UID).set({
      userId: MERCHANT_UID,
      displayName: "রহিম স্টোর",
      preferredLanguage: "bn",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Cross-user PII read/update/delete rejected
  await assertFails(intruderDb.collection("users").doc(MERCHANT_UID).get());
  await assertFails(
    intruderDb.collection("users").doc(MERCHANT_UID).update({ displayName: "Hacked" })
  );
  await assertFails(intruderDb.collection("users").doc(MERCHANT_UID).delete());

  const ownerDoc = merchantDb.collection("users").doc(MERCHANT_UID);
  const intruderRef = intruderDb.collection("users").doc(MERCHANT_UID);

  // 1. businesses (extra fields + long name allowed)
  await assertSucceeds(
    ownerDoc.collection("businesses").doc("biz.custom@1").set({
      ownerUid: MERCHANT_UID,
      name: longText,
      defaultBusiness: true,
      discoverable: false,
      qrToken: "QR1",
      customTheme: "emerald",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(intruderRef.collection("businesses").get());

  // 2. parties
  await assertSucceeds(
    ownerDoc.collection("parties").doc("party_1").set({
      ownerUid: MERCHANT_UID,
      businessId: "biz.custom@1",
      name: "করিম",
      note: longText,
      partyType: "CUSTOMER",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(intruderRef.collection("parties").doc("party_1").get());

  // 3. ledger_transactions (flexible extra fields & timestamps allowed)
  const txRef = ownerDoc.collection("ledger_transactions").doc("tx_uuid_101");
  await assertSucceeds(
    txRef.set({
      ownerUid: MERCHANT_UID,
      businessId: "biz.custom@1",
      partyId: "party_1",
      txType: "CREDIT_SALE",
      amountPaisa: 150000,
      paidPaisa: 50000,
      duePaisa: 100000,
      txDateEpochMs: Date.now(),
      note: longText,
      extraTag: "retail",
      version: 1,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: ts,
    })
  );
  await assertSucceeds(txRef.update({ note: "Updated note", customFlag: true }));
  await assertFails(intruderRef.collection("ledger_transactions").doc("tx_uuid_101").delete());

  // 4. products
  await assertSucceeds(
    ownerDoc.collection("products").doc("prod_1").set({
      ownerUid: MERCHANT_UID,
      businessId: "biz.custom@1",
      name: "সয়াবিন তেল",
      unit: "লিটার",
      buyPricePaisa: 16000,
      sellPricePaisa: 17500,
      stockQty: 50,
      lowStockThreshold: 5,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(intruderRef.collection("products").doc("prod_1").update({ stockQty: 0 }));

  // 5. stock_movements (owner create, update, delete all allowed)
  const stockRef = ownerDoc.collection("stock_movements").doc("mov_1");
  await assertSucceeds(
    stockRef.set({
      ownerUid: MERCHANT_UID,
      businessId: "biz.custom@1",
      productId: "prod_1",
      movementType: "IN",
      qtyDelta: 20,
      note: longText,
      occurredAtEpochMs: Date.now(),
      createdAt: ts,
    })
  );
  await assertSucceeds(stockRef.update({ note: "Correction" }));
  await assertFails(intruderRef.collection("stock_movements").doc("mov_1").get());
  await assertSucceeds(stockRef.delete());

  // 6. audit_logs (owner create, update, delete all allowed; intruder blocked)
  const auditRef = ownerDoc.collection("audit_logs").doc("log_1");
  await assertSucceeds(
    auditRef.set({
      ownerUid: MERCHANT_UID,
      targetUuid: "tx_uuid_101",
      entityType: "LEDGER_TX",
      action: "CREATE",
      previousSummary: "",
      newSummary: longText,
      actorUid: MERCHANT_UID,
      occurredAtEpochMs: Date.now(),
      createdAt: ts,
    })
  );
  await assertSucceeds(auditRef.update({ newSummary: "Owner updated note" }));
  await assertFails(intruderRef.collection("audit_logs").doc("log_1").update({ newSummary: "Hijacked" }));
  await assertSucceeds(auditRef.delete());

  // 7. sms_logs (owner read/write allowed; intruder blocked)
  const smsRef = ownerDoc.collection("sms_logs").doc("sms_1");
  await assertSucceeds(
    smsRef.set({
      ownerUid: MERCHANT_UID,
      businessId: "biz.custom@1",
      partyId: "party_1",
      partyName: "করিম",
      phoneNumber: "01711223344",
      templateType: "DUE_REMINDER",
      messageBody: longText,
      deliveryChannel: "SMS_APP",
      relatedAmountPaisa: 50000,
      balanceDuePaisa: 120000,
      sentAtEpochMs: Date.now(),
      createdAt: ts,
    })
  );
  await assertSucceeds(ownerDoc.collection("sms_logs").get());
  await assertFails(intruderRef.collection("sms_logs").doc("sms_1").get());
  await assertFails(intruderRef.collection("sms_logs").doc("sms_1").delete());
  await assertSucceeds(smsRef.delete());
});

test("Opt-in shop_directory allows discoverable queries while protecting write ownership", async () => {
  const merchantDb = testEnv.authenticatedContext(MERCHANT_UID).firestore();
  const customerDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const ts = pastDate(10000);

  // Checking non-existent doc before create succeeds
  await assertSucceeds(merchantDb.collection("shop_directory").doc("biz_1").get());

  // Cannot create shop_directory entry claiming someone else's ownerUid
  await assertFails(
    customerDb.collection("shop_directory").doc("biz_spoof").set({
      ownerUid: MERCHANT_UID,
      businessId: "biz_spoof",
      shopName: "Spoof Shop",
      phoneNormalized: "01711223344",
      qrToken: "TOKEN",
      discoverable: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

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

  // Unfiltered directory scan fails
  await assertFails(customerDb.collection("shop_directory").get());

  // Non-owner cannot overwrite or delete shop directory entry
  await assertFails(
    customerDb.collection("shop_directory").doc("biz_1").update({ shopName: "Hijacked Shop" })
  );
  await assertFails(customerDb.collection("shop_directory").doc("biz_1").delete());

  // Owner can update & delete
  await assertSucceeds(
    merchantDb.collection("shop_directory").doc("biz_1").update({ shopName: "নতুন নাম" })
  );
  await assertSucceeds(merchantDb.collection("shop_directory").doc("biz_1").delete());
});

test("Canonical shared_transactions enforce two-party UID membership and deny deletes", async () => {
  const merchantDb = testEnv.authenticatedContext(MERCHANT_UID).firestore();
  const customerDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const intruderDb = testEnv.authenticatedContext(INTRUDER_UID).firestore();
  const ts = pastDate(10000);

  const txRefCustomer = customerDb.collection("shared_transactions").doc("shared_tx_1");
  const txRefMerchant = merchantDb.collection("shared_transactions").doc("shared_tx_1");

  // Checking non-existent shared tx before create (used by SyncEngine) succeeds
  await assertSucceeds(txRefCustomer.get());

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
    note: "মাসের শেষে পরিশোধ ".repeat(30),
    txDateEpochMs: Date.now() - 2000,
    status: "PENDING_APPROVAL",
    version: 1,
    createdAt: ts,
    updatedAt: ts,
  };

  // Intruder cannot create on behalf of merchant & customer
  await assertFails(
    intruderDb.collection("shared_transactions").doc("shared_bad").set(baseTx)
  );

  // Participant creates shared transaction
  await assertSucceeds(txRefCustomer.set(baseTx));

  // Intruder cannot read, list, update, or delete
  await assertFails(intruderDb.collection("shared_transactions").doc("shared_tx_1").get());
  await assertFails(intruderDb.collection("shared_transactions").get());
  await assertFails(
    intruderDb.collection("shared_transactions").doc("shared_tx_1").update({ status: "APPROVED" })
  );

  // Filtered list queries succeed for merchant and customer
  await assertSucceeds(
    merchantDb.collection("shared_transactions").where("merchantUid", "==", MERCHANT_UID).get()
  );
  await assertSucceeds(
    customerDb.collection("shared_transactions").where("customerUid", "==", CUSTOMER_UID).get()
  );

  // Participants can update fields flexibly
  await assertSucceeds(
    txRefMerchant.update({
      status: "APPROVED",
      version: 2,
      updatedAt: pastDate(2000),
    })
  );

  // Neither party can reassign merchantUid or customerUid
  await assertFails(txRefCustomer.update({ merchantUid: INTRUDER_UID }));
  await assertFails(txRefMerchant.update({ customerUid: INTRUDER_UID }));

  // Delete is strictly forbidden for all users
  await assertFails(txRefMerchant.delete());
  await assertFails(txRefCustomer.delete());
  await assertFails(intruderDb.collection("shared_transactions").doc("shared_tx_1").delete());
});
