package com.nishan.attendance.ui.screens

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FlashlightOff
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.nishan.attendance.data.ApiErrorResponse
import com.nishan.attendance.data.MarkSuccessResponse
import com.nishan.attendance.data.StudentProfile
import com.nishan.attendance.ui.components.ConnectionDotPill
import com.nishan.attendance.ui.components.StatusChip
import com.nishan.attendance.ui.components.UserAvatar
import com.nishan.attendance.ui.theme.NishanColors
import java.util.concurrent.Executors

sealed interface ScanSheetState {
    data class Success(val data: MarkSuccessResponse) : ScanSheetState
    data class Rejected(val error: ApiErrorResponse) : ScanSheetState
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentScannerScreen(
    student: StudentProfile,
    isOnline: Boolean,
    verifyingCode: String?,
    sheetState: ScanSheetState?,
    hasCameraPermission: Boolean,
    onRequestCameraPermission: () -> Unit,
    onBarcodeDetected: (String) -> Unit,
    onDismissSheet: () -> Unit,
    onOpenHistory: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    var zoom2x by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }

    val isAnalysisPaused = verifyingCode != null || sheetState != null

    Scaffold(containerColor = Color.White) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Top Bar matching .Student/02 · Live scanner.png
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    UserAvatar(name = student.name, pictureUrl = student.pictureUrl, size = 38.dp)
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(NishanColors.LavenderTint)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "STUDENT · ${student.sectionCode}",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = NishanColors.PrimaryIndigo
                        )
                        Text(
                            text = student.registrationNumber,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = NishanColors.HeroMidnight
                        )
                    }
                }

                ConnectionDotPill(isOnline = isOnline)

                Row {
                    IconButton(onClick = onOpenHistory) {
                        Icon(Icons.Outlined.History, contentDescription = "History", tint = NishanColors.TextPrimary)
                    }
                    IconButton(onClick = onSignOut) {
                        Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = "Sign Out", tint = NishanColors.TextPrimary)
                    }
                }
            }

            // CameraX Viewfinder (~72% of screen)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color(0xFF0F172A))
            ) {
                if (hasCameraPermission) {
                    CameraBarcodePreview(
                        isPaused = isAnalysisPaused,
                        zoom2x = zoom2x,
                        torchOn = torchOn,
                        onCameraReady = { cameraRef = it },
                        onCodeDetected = onBarcodeDetected
                    )
                } else {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Camera permission is required to scan NISHAN barcodes.", color = Color.White)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onRequestCameraPermission) {
                            Text("Grant Camera Permission")
                        }
                    }
                }

                // Top Overlay Pills: LIVE CAMERA / ANALYSIS PAUSED & CODE 128
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xB30F172A))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (isAnalysisPaused) Color(0xFFA5B4FC) else Color(0xFF34D399))
                        )
                        Text(
                            text = if (isAnalysisPaused) "ANALYSIS PAUSED" else "LIVE CAMERA",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xB30F172A))
                            .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(999.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "CODE 128",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Wide Horizontal Code 128 Corner-Bracket Reticle + Pill
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    HorizontalReticleBox(
                        modifier = Modifier
                            .fillMaxWidth(0.78f)
                            .height(104.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xD90F172A))
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = if (verifyingCode != null) "Barcode captured" else "Align barcode • Updates every 5s",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Bottom Camera Controls: 1x / 2x Zoom & Torch Off/On
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xCC0F172A))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(false to "1x", true to "2x").forEach { (is2x, label) ->
                            val selected = zoom2x == is2x
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) NishanColors.LavenderTint else Color.Transparent)
                                    .clickable {
                                        zoom2x = is2x
                                        cameraRef?.cameraControl?.setZoomRatio(if (is2x) 2.0f else 1.0f)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) NishanColors.HeroMidnight else Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (torchOn) NishanColors.AmberSolid else Color(0xCC0F172A))
                            .clickable {
                                torchOn = !torchOn
                                cameraRef?.cameraControl?.enableTorch(torchOn)
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (torchOn) Icons.Outlined.FlashlightOn else Icons.Outlined.FlashlightOff,
                            contentDescription = "Torch",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (torchOn) "On" else "Off",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Bottom Status Card (Ready / Verifying / Offline)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = NishanColors.BgSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(NishanColors.LavenderTint)
                        ) {
                            if (verifyingCode != null) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.5.dp,
                                    color = NishanColors.PrimaryIndigo
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.QrCodeScanner,
                                    contentDescription = null,
                                    tint = NishanColors.PrimaryIndigo
                                )
                            }
                        }
                        Column {
                            Text(
                                text = when {
                                    verifyingCode != null -> "Verifying $verifyingCode..."
                                    !isOnline -> "Server offline"
                                    else -> "Ready to scan"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = NishanColors.TextPrimary
                            )
                            Text(
                                text = when {
                                    verifyingCode != null -> "Checking attendance with the server"
                                    !isOnline -> "Reconnect to mark attendance"
                                    else -> "Point at NISHAN display"
                                },
                                fontSize = 12.sp,
                                color = NishanColors.TextMuted
                            )
                        }
                    }
                }
            }
        }
    }

    // 201 Created / 400 Bad Request Result Bottom Sheet
    if (sheetState != null) {
        val modalState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismissSheet,
            sheetState = modalState,
            containerColor = Color.White
        ) {
            when (sheetState) {
                is ScanSheetState.Success -> {
                    triggerHaptic(context, isError = false)
                    val d = sheetState.data
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(NishanColors.GreenBg)
                            ) {
                                Icon(Icons.Outlined.Check, contentDescription = null, tint = NishanColors.GreenText)
                            }
                            StatusChip("201 CREATED", NishanColors.GreenText, NishanColors.GreenBg)
                        }

                        Spacer(Modifier.height(14.dp))
                        Text("Attendance Marked", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = NishanColors.TextPrimary)
                        Text("Your check-in has been recorded.", fontSize = 14.sp, color = NishanColors.TextMuted)

                        Spacer(Modifier.height(16.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = NishanColors.BgSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, NishanColors.BorderLight, RoundedCornerShape(14.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Course / Section", color = NishanColors.TextMuted, fontSize = 13.sp)
                                    Text("${d.subject} / ${d.section}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Teacher", color = NishanColors.TextMuted, fontSize = 13.sp)
                                    Text(d.teacherLabel, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Marked at ${d.markedAt.takeLast(9).take(8)}",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                    StatusChip("${d.delaySeconds}s delay", NishanColors.GreenText, NishanColors.GreenBg)
                                }
                            }
                        }

                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = onDismissSheet,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NishanColors.PrimaryIndigo),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Text("Done", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                        Spacer(Modifier.height(22.dp))
                    }
                }

                is ScanSheetState.Rejected -> {
                    triggerHaptic(context, isError = true)
                    val (title, subtitle) = mapErrorCopy(sheetState.error)
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(NishanColors.RedBg)
                            ) {
                                Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = NishanColors.RedText)
                            }
                            StatusChip("400 BAD REQUEST", NishanColors.RedText, NishanColors.RedBg)
                        }

                        Spacer(Modifier.height(14.dp))
                        Text("Not Marked", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = NishanColors.TextPrimary)
                        Text("Your check-in was not recorded.", fontSize = 14.sp, color = NishanColors.TextMuted)

                        Spacer(Modifier.height(16.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = NishanColors.AmberBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = when (sheetState.error.error) {
                                        "NO_ACTIVE_SESSION" -> Icons.Outlined.CalendarToday
                                        "ALREADY_MARKED" -> Icons.Outlined.Check
                                        else -> Icons.Outlined.Schedule
                                    },
                                    contentDescription = null,
                                    tint = NishanColors.AmberText
                                )
                                Column {
                                    Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = NishanColors.TextPrimary)
                                    Text(subtitle, fontSize = 12.sp, color = NishanColors.AmberText)
                                }
                            }
                        }

                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = onDismissSheet,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NishanColors.PrimaryIndigo),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Text("Scan Again", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                        Spacer(Modifier.height(22.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun HorizontalReticleBox(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = 3.dp.toPx()
        val corner = 20.dp.toPx()
        val color = Color(0xFFC4B5FD)
        drawRoundRect(
            color = Color(0x22000000),
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(12.dp.toPx())
        )
        val path = Path().apply {
            // Top-left
            moveTo(0f, corner); lineTo(0f, 0f); lineTo(corner, 0f)
            // Top-right
            moveTo(size.width - corner, 0f); lineTo(size.width, 0f); lineTo(size.width, corner)
            // Bottom-left
            moveTo(0f, size.height - corner); lineTo(0f, size.height); lineTo(corner, size.height)
            // Bottom-right
            moveTo(size.width - corner, size.height); lineTo(size.width, size.height); lineTo(size.width, size.height - corner)
        }
        drawPath(path, color = color, style = Stroke(width = stroke, cap = StrokeCap.Round))
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraBarcodePreview(
    isPaused: Boolean,
    zoom2x: Boolean,
    torchOn: Boolean,
    onCameraReady: (Camera) -> Unit,
    onCodeDetected: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_CODE_128)
                .build()
        )
    }
    val hex8Regex = remember { Regex("^[0-9A-Fa-f]{8}$") }
    val currentIsPaused by rememberUpdatedState(isPaused)

    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            val provider = future.get()
            val preview = Preview.Builder().build().apply {
                surfaceProvider = previewView.surfaceProvider
            }
            val analyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .apply {
                    setAnalyzer(executor) { proxy ->
                        val mediaImage = proxy.image
                        if (mediaImage == null || currentIsPaused) {
                            proxy.close()
                            return@setAnalyzer
                        }
                        val img = InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees)
                        scanner.process(img)
                            .addOnSuccessListener { barcodes ->
                                val match = barcodes.firstNotNullOfOrNull { bc ->
                                    bc.rawValue?.trim()?.takeIf { hex8Regex.matches(it) }
                                }
                                if (match != null) {
                                    onCodeDetected(match.uppercase())
                                }
                            }
                            .addOnCompleteListener { proxy.close() }
                    }
                }
            provider.unbindAll()
            val cam = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analyzer)
            cam.cameraControl.setZoomRatio(if (zoom2x) 2.0f else 1.0f)
            cam.cameraControl.enableTorch(torchOn)
            onCameraReady(cam)
        }
        future.addListener(listener, ContextCompat.getMainExecutor(context))
        onDispose {
            runCatching { future.get().unbindAll() }
            executor.shutdown()
            scanner.close()
        }
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}

private fun mapErrorCopy(err: ApiErrorResponse): Pair<String, String> = when (err.error) {
    "BARCODE_EXPIRED" -> "Code expired" to (err.message ?: "Wait for the next barcode, then try again.")
    "ALREADY_MARKED" -> "Already marked" to "You've already checked in for this session."
    "NO_ACTIVE_SESSION" -> "No active session" to "Ask your teacher to start an attendance session."
    "WRONG_SECTION" -> "Wrong section" to (err.message ?: "This session belongs to another section.")
    "DEVICE_MISMATCH" -> "Device mismatch" to (err.message ?: "Account is bound to another phone.")
    else -> "Invalid code" to (err.message ?: "Scan the barcode on the NISHAN display.")
}

private fun triggerHaptic(context: Context, isError: Boolean) {
    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        vm.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }
    if (isError) {
        vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 70, 60, 70), -1))
    } else {
        vibrator.vibrate(VibrationEffect.createOneShot(90, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}
