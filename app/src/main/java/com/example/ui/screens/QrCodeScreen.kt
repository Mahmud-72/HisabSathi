package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.LocalStrings
import com.example.data.remote.ShopDirectoryEntry
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.theme.LocalHisabColors
import com.example.ui.viewmodel.HisabUiState
import com.example.util.QrCodeHelper
import com.example.util.QrImageAnalyzer
import com.example.util.ScannedShopQr
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrCodeScreen(
    state: HisabUiState,
    initialTab: Int,
    onBack: () -> Unit,
    onLinkScannedShop: (ShopDirectoryEntry) -> Unit
) {
    val strings = LocalStrings.current
    val hisabColors = LocalHisabColors.current
    val lang = state.preferences.language
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    BackHandler(onBack = onBack)

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    var selectedBizId by remember(state.activeBusiness?.id) {
        mutableStateOf(state.activeBusiness?.id ?: state.businesses.firstOrNull()?.id ?: "")
    }
    val selectedBiz = state.businesses.firstOrNull { it.id == selectedBizId } ?: state.activeBusiness

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    var scannedShop by remember { mutableStateOf<ScannedShopQr?>(null) }
    var manualPayloadInput by remember { mutableStateOf("") }
    var qrError by remember { mutableStateOf<String?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = { Text(strings.qrTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("qr_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.cancel)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text(strings.qrMyShopTab) },
                    modifier = Modifier.testTag("qr_tab_my_shop")
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text(strings.qrScanTab) },
                    modifier = Modifier.testTag("qr_tab_scan")
                )
            }

            if (selectedTab == 0) {
                if (state.businesses.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.businesses.forEach { biz ->
                            FilterChip(
                                selected = biz.id == selectedBiz?.id,
                                onClick = { selectedBizId = biz.id },
                                label = { Text(biz.name) }
                            )
                        }
                    }
                }

                if (selectedBiz == null) {
                    Text(if (lang == AppLanguage.BN) "ব্যবসা পাওয়া যায়নি।" else "No business found.")
                } else {
                    val payload = remember(selectedBiz) {
                        QrCodeHelper.buildShopQrPayload(
                            businessId = selectedBiz.id,
                            ownerUid = selectedBiz.ownerUid,
                            shopName = selectedBiz.name,
                            phone = selectedBiz.phone ?: "",
                            qrToken = selectedBiz.qrToken
                        )
                    }
                    val bitmap = remember(payload) { QrCodeHelper.generateQrBitmap(payload, 560) }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, hisabColors.cardBorder),
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Storefront,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(selectedBiz.name, style = MaterialTheme.typography.headlineSmall)
                            if (!selectedBiz.phone.isNullOrBlank()) {
                                Text(
                                    selectedBiz.phone,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Surface(
                                    color = hisabColors.pendingContainer,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = if (lang == AppLanguage.BN)
                                            "টিপস: সেটিংস থেকে দোকানের মোবাইল নম্বর যোগ করলে ক্রেতারা সহজে খুঁজে পাবেন।"
                                        else
                                            "Tip: Add your shop phone number in Settings so customers can also find you by phone.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = hisabColors.onPendingContainer,
                                        modifier = Modifier.padding(10.dp),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = strings.myShopQr,
                                    modifier = Modifier
                                        .size(240.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .testTag("my_shop_qr_image")
                                )
                            }

                            Text(
                                text = "Token: ${selectedBiz.qrToken}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            OutlinedButton(
                                onClick = {
                                    bitmap?.let { bmp ->
                                        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                                        val file = File(dir, "hisabsathi_qr_${selectedBiz.id}.png")
                                        FileOutputStream(file).use { out ->
                                            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                                        }
                                        val uri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            file
                                        )
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "image/png"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            putExtra(Intent.EXTRA_TEXT, "${selectedBiz.name} — ${strings.appName}")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(share, strings.myShopQr))
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("btn_share_qr")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(if (lang == AppLanguage.BN) "দোকানের QR শেয়ার করুন" else "Share Shop QR")
                            }
                        }
                    }
                }
            } else {
                // Scan QR Tab
                if (scannedShop != null) {
                    val shop = scannedShop!!
                    Card(
                        colors = CardDefaults.cardColors(containerColor = hisabColors.receivableContainer),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scanned_shop_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = hisabColors.receivable)
                                Spacer(Modifier.width(8.dp))
                                Text(shop.shopName, style = MaterialTheme.typography.headlineSmall)
                            }
                            if (shop.phone.isNotBlank()) {
                                Text(shop.phone, style = MaterialTheme.typography.titleMedium)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { scannedShop = null },
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Text(strings.cancel)
                                }
                                Button(
                                    onClick = {
                                        if (shop.ownerUid == state.currentUserId) {
                                            qrError = if (lang == AppLanguage.BN)
                                                "নিজের দোকান ক্রেতা তালিকায় যুক্ত করা যাবে না।"
                                            else
                                                "You cannot link your own shop as a customer debt."
                                        } else {
                                            onLinkScannedShop(
                                                ShopDirectoryEntry(
                                                    id = shop.businessId,
                                                    ownerUid = shop.ownerUid,
                                                    businessId = shop.businessId,
                                                    shopName = shop.shopName,
                                                    phoneNormalized = shop.phone,
                                                    qrToken = shop.qrToken,
                                                    discoverable = true
                                                )
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("btn_confirm_link_scanned_shop")
                                ) {
                                    Text(if (lang == AppLanguage.BN) "দোকান যুক্ত করুন" else "Link Shop")
                                }
                            }
                        }
                    }
                } else if (!hasCameraPermission) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, hisabColors.cardBorder),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = strings.qrPermissionNeeded,
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("btn_grant_camera_permission")
                            ) {
                                Text(strings.grantCameraPermission)
                            }
                        }
                    }
                } else {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(290.dp)
                    ) {
                        QrCameraPreview(
                            onCodeDetected = { raw ->
                                val parsed = QrCodeHelper.parseShopQrPayload(raw)
                                if (parsed != null) {
                                    scannedShop = parsed
                                    qrError = null
                                }
                            }
                        )
                    }
                }

                if (qrError != null) {
                    Text(
                        text = qrError!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                // Manual QR Payload fallback (useful on devices without camera or pasted QR code)
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, hisabColors.cardBorder),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (lang == AppLanguage.BN) "QR কোড পেস্ট করে যুক্ত করুন" else "Or Paste Shop QR Code",
                            style = MaterialTheme.typography.titleMedium
                        )
                        OutlinedTextField(
                            value = manualPayloadInput,
                            onValueChange = {
                                manualPayloadInput = it
                                qrError = null
                            },
                            placeholder = { Text("HS1|...") },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewOnFocus(extraBottomDp = 88.dp)
                                .testTag("manual_qr_payload_input")
                        )
                        OutlinedButton(
                            onClick = {
                                val parsed = QrCodeHelper.parseShopQrPayload(manualPayloadInput)
                                if (parsed != null) {
                                    scannedShop = parsed
                                    qrError = null
                                } else {
                                    qrError = if (lang == AppLanguage.BN) "সঠিক হিসাবসাথী QR কোড নয়" else "Invalid HisabSathi QR payload"
                                }
                            },
                            enabled = manualPayloadInput.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("btn_parse_manual_qr")
                        ) {
                            Text(strings.confirm)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun QrCameraPreview(onCodeDetected: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember { PreviewView(context) }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            runCatching {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also {
                        it.setAnalyzer(executor, QrImageAnalyzer(onCodeDetected))
                    }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
            }
        }
        cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))
        onDispose {
            runCatching {
                cameraProviderFuture.get().unbindAll()
            }
            executor.shutdown()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )
    }
}
