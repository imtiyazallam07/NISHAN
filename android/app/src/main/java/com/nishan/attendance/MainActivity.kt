package com.nishan.attendance

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.nishan.attendance.data.ActiveSessionInfo
import com.nishan.attendance.data.ApiErrorResponse
import com.nishan.attendance.data.ApiFactory
import com.nishan.attendance.data.GoogleAuthRequest
import com.nishan.attendance.data.LocalStore
import com.nishan.attendance.data.ManualAttendanceRequest
import com.nishan.attendance.data.MarkAttendanceRequest
import com.nishan.attendance.data.NishanApi
import com.nishan.attendance.data.SectionItem
import com.nishan.attendance.data.SectionStudentItem
import com.nishan.attendance.data.SessionRosterResponse
import com.nishan.attendance.data.StartSessionRequest
import com.nishan.attendance.data.StopSessionRequest
import com.nishan.attendance.data.StudentHistoryItem
import com.nishan.attendance.data.StudentOnboardingRequest
import com.nishan.attendance.data.TeacherSessionSummary
import com.nishan.attendance.data.TeachingAssignmentItem
import com.nishan.attendance.ui.screens.LoginScreen
import com.nishan.attendance.ui.screens.OnboardingScreen
import com.nishan.attendance.ui.screens.ScanSheetState
import com.nishan.attendance.ui.screens.StudentHistoryScreen
import com.nishan.attendance.ui.screens.StudentScannerScreen
import com.nishan.attendance.ui.screens.TeacherShell
import com.nishan.attendance.ui.theme.NishanTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NishanTheme {
                NishanRoot()
            }
        }
    }
}

private enum class ScreenRoute { LOGIN, ONBOARDING, STUDENT_SCANNER, STUDENT_HISTORY, TEACHER }

@Composable
private fun NishanRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { LocalStore(context) }
    val deviceId = remember { store.getOrCreateDeviceId() }

    var baseUrl by remember { mutableStateOf(store.getBaseUrl(BuildConfig.BASE_URL)) }
    var api by remember(baseUrl) { mutableStateOf<NishanApi>(ApiFactory.create(baseUrl, store)) }

    var route by remember {
        mutableStateOf(
            when {
                store.token == null -> ScreenRoute.LOGIN
                store.role == "teacher" -> ScreenRoute.TEACHER
                store.needsOnboarding -> ScreenRoute.ONBOARDING
                else -> ScreenRoute.STUDENT_SCANNER
            }
        )
    }

    var isOnline by remember { mutableStateOf(true) }
    var isAuthLoading by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    // Student state
    var sections by remember { mutableStateOf<List<SectionItem>>(emptyList()) }
    var verifyingCode by remember { mutableStateOf<String?>(null) }
    var scanSheet by remember { mutableStateOf<ScanSheetState?>(null) }
    var studentHistory by remember { mutableStateOf(store.getCachedStudentHistory()) }

    // Teacher state
    var assignments by remember { mutableStateOf<List<TeachingAssignmentItem>>(emptyList()) }
    var activeSession by remember { mutableStateOf<ActiveSessionInfo?>(null) }
    var roster by remember { mutableStateOf<SessionRosterResponse?>(null) }
    var sectionStudents by remember { mutableStateOf<List<SectionStudentItem>>(emptyList()) }
    var teacherSessions by remember { mutableStateOf<List<TeacherSessionSummary>>(emptyList()) }
    var lastSyncedLabel by remember { mutableStateOf("Syncing...") }
    var teacherBusy by remember { mutableStateOf(false) }

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val camPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPerm = granted
    }

    // Periodic server connectivity check (every 15s)
    LaunchedEffect(api) {
        while (true) {
            isOnline = runCatching { api.health().isSuccessful }.getOrDefault(false)
            delay(15_000)
        }
    }

    // Load sections when on Onboarding
    LaunchedEffect(route, api) {
        if (route == ScreenRoute.ONBOARDING) {
            runCatching { api.getSections() }.onSuccess { resp ->
                if (resp.isSuccessful) sections = resp.body().orEmpty()
            }
        } else if (route == ScreenRoute.STUDENT_HISTORY) {
            runCatching { api.getStudentHistory() }.onSuccess { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body().orEmpty()
                    studentHistory = body
                    store.saveStudentHistory(body)
                }
            }
        } else if (route == ScreenRoute.TEACHER) {
            runCatching { api.getTeacherAssignments() }.onSuccess { resp ->
                if (resp.isSuccessful) {
                    assignments = resp.body()?.assignments.orEmpty()
                    activeSession = resp.body()?.activeSession
                }
            }
            runCatching { api.getTeacherSessions() }.onSuccess { resp ->
                if (resp.isSuccessful) teacherSessions = resp.body().orEmpty()
            }
        }
    }

    // Weak-network friendly 7s incremental polling for Teacher active roster
    LaunchedEffect(route, activeSession?.sessionId, api) {
        val sessId = activeSession?.sessionId ?: return@LaunchedEffect
        if (route != ScreenRoute.TEACHER) return@LaunchedEffect
        roster = store.getCachedTeacherRoster(sessId)
        while (true) {
            val resp = runCatching { api.getSessionRoster(sessId) }.getOrNull()
            if (resp != null && resp.isSuccessful && resp.body() != null) {
                val r = resp.body()!!
                roster = r
                store.saveTeacherRoster(sessId, r)
                isOnline = true
                val hhmm = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
                lastSyncedLabel = "Last synced $hhmm · 7s auto-poll"
            } else {
                isOnline = false
                lastSyncedLabel = "Offline · retrying automatically"
            }
            delay(7_000)
        }
    }

    fun signOut() {
        scope.launch {
            runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
            store.clearAuth()
            authError = null
            route = ScreenRoute.LOGIN
        }
    }

    fun performGoogleSignIn() {
        scope.launch {
            isAuthLoading = true
            authError = null
            try {
                if (BuildConfig.GOOGLE_WEB_CLIENT_ID.startsWith("YOUR_")) {
                    authError = "Google Web Client ID is not configured in android/env.json."
                    return@launch
                }
                val cm = CredentialManager.create(context)
                val result = try {
                    val googleIdOption = GetGoogleIdOption.Builder()
                        .setFilterByAuthorizedAccounts(false)
                        .setServerClientId(BuildConfig.GOOGLE_WEB_CLIENT_ID)
                        .build()
                    val req = GetCredentialRequest.Builder()
                        .addCredentialOption(googleIdOption)
                        .build()
                    cm.getCredential(context, req)
                } catch (_: NoCredentialException) {
                    val signInOption = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID)
                        .build()
                    val fallbackReq = GetCredentialRequest.Builder()
                        .addCredentialOption(signInOption)
                        .build()
                    cm.getCredential(context, fallbackReq)
                }
                val cred = result.credential
                if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                    val resp = api.authGoogle(GoogleAuthRequest(googleCred.idToken, deviceId))
                    if (resp.isSuccessful && resp.body() != null) {
                        val body = resp.body()!!
                        store.token = body.token
                        store.role = body.role
                        store.needsOnboarding = body.needsOnboarding
                        if (body.role == "teacher" && body.teacher != null) {
                            store.saveTeacher(body.teacher)
                            route = ScreenRoute.TEACHER
                        } else if (body.needsOnboarding && body.prefill != null) {
                            store.savePrefill(body.prefill)
                            route = ScreenRoute.ONBOARDING
                        } else if (body.student != null) {
                            store.saveStudent(body.student)
                            route = ScreenRoute.STUDENT_SCANNER
                        }
                    } else {
                        authError = ApiFactory.parseError(resp).message ?: "Sign-in rejected."
                    }
                } else {
                    authError = "Unsupported credential returned."
                }
            } catch (e: Exception) {
                authError = e.localizedMessage ?: "Google Sign-In failed."
            } finally {
                isAuthLoading = false
            }
        }
    }

    when (route) {
        ScreenRoute.LOGIN -> LoginScreen(
            deviceId = deviceId,
            currentBaseUrl = baseUrl,
            isLoading = isAuthLoading,
            errorMessage = authError,
            onGoogleSignIn = ::performGoogleSignIn,
            onSaveBaseUrl = { newUrl ->
                store.setBaseUrl(newUrl)
                baseUrl = store.getBaseUrl(BuildConfig.BASE_URL)
            }
        )

        ScreenRoute.ONBOARDING -> OnboardingScreen(
            prefill = store.getPrefill() ?: com.nishan.attendance.data.GooglePrefill("", "", null),
            sections = sections,
            isLoading = isAuthLoading,
            errorMessage = authError,
            onSubmit = { name, regNo, phone, secId, serialNo ->
                scope.launch {
                    isAuthLoading = true
                    authError = null
                    try {
                        val resp = api.completeOnboarding(
                            StudentOnboardingRequest(name, regNo, phone, secId, serialNo, deviceId)
                        )
                        if (resp.isSuccessful && resp.body()?.student != null) {
                            val body = resp.body()!!
                            store.token = body.token
                            store.needsOnboarding = false
                            store.saveStudent(body.student!!)
                            route = ScreenRoute.STUDENT_SCANNER
                        } else {
                            authError = ApiFactory.parseError(resp).message ?: "Onboarding failed."
                        }
                    } catch (e: Exception) {
                        authError = e.localizedMessage ?: "Network error."
                    } finally {
                        isAuthLoading = false
                    }
                }
            },
            onSignOut = ::signOut
        )

        ScreenRoute.STUDENT_SCANNER -> {
            val student = store.getStudent()
            if (student == null) {
                signOut()
            } else {
                StudentScannerScreen(
                    student = student,
                    isOnline = isOnline,
                    verifyingCode = verifyingCode,
                    sheetState = scanSheet,
                    hasCameraPermission = hasCameraPerm,
                    onRequestCameraPermission = { camPermLauncher.launch(Manifest.permission.CAMERA) },
                    onBarcodeDetected = { hexCode ->
                        if (verifyingCode != null || scanSheet != null) return@StudentScannerScreen
                        verifyingCode = hexCode
                        scope.launch {
                            try {
                                val resp = api.markAttendance(MarkAttendanceRequest(hexCode, deviceId))
                                if (resp.isSuccessful && resp.body() != null) {
                                    isOnline = true
                                    scanSheet = ScanSheetState.Success(resp.body()!!)
                                } else {
                                    scanSheet = ScanSheetState.Rejected(ApiFactory.parseError(resp))
                                }
                            } catch (e: Exception) {
                                isOnline = false
                                scanSheet = ScanSheetState.Rejected(
                                    ApiErrorResponse("rejected", "NETWORK_ERROR", "Weak network or server unreachable. Try again.")
                                )
                            } finally {
                                verifyingCode = null
                            }
                        }
                    },
                    onDismissSheet = { scanSheet = null },
                    onOpenHistory = { route = ScreenRoute.STUDENT_HISTORY },
                    onSignOut = ::signOut
                )
            }
        }

        ScreenRoute.STUDENT_HISTORY -> StudentHistoryScreen(
            items = studentHistory,
            onBack = { route = ScreenRoute.STUDENT_SCANNER }
        )

        ScreenRoute.TEACHER -> {
            val teacher = store.getTeacher()
            if (teacher == null) {
                signOut()
            } else {
                TeacherShell(
                    teacher = teacher,
                    isOnline = isOnline,
                    assignments = assignments,
                    activeSession = activeSession,
                    roster = roster,
                    sectionStudents = sectionStudents,
                    sessionsHistory = teacherSessions,
                    lastSyncedLabel = lastSyncedLabel,
                    isBusy = teacherBusy,
                    onStartSession = { asgId, mins ->
                        scope.launch {
                            teacherBusy = true
                            runCatching { api.startSession(StartSessionRequest(asgId, mins)) }.onSuccess { resp ->
                                if (resp.isSuccessful && resp.body() != null) {
                                    val s = resp.body()!!
                                    activeSession = ActiveSessionInfo(
                                        s.sessionId, s.assignmentId, s.sectionCode, s.subjectCode, s.subjectName, s.startsAt, s.endsAt
                                    )
                                }
                            }
                            teacherBusy = false
                        }
                    },
                    onStopSession = { sessId ->
                        scope.launch {
                            teacherBusy = true
                            runCatching { api.stopSession(StopSessionRequest(sessId)) }.onSuccess { resp ->
                                if (resp.isSuccessful) {
                                    activeSession = null
                                    runCatching { api.getTeacherSessions() }.onSuccess { h ->
                                        if (h.isSuccessful) teacherSessions = h.body().orEmpty()
                                    }
                                }
                            }
                            teacherBusy = false
                        }
                    },
                    onRefreshRoster = {
                        val sessId = activeSession?.sessionId ?: return@TeacherShell
                        scope.launch {
                            runCatching { api.getSessionRoster(sessId) }.onSuccess { resp ->
                                if (resp.isSuccessful && resp.body() != null) {
                                    roster = resp.body()!!
                                    store.saveTeacherRoster(sessId, roster!!)
                                }
                            }
                        }
                    },
                    onLoadSectionStudents = { secId ->
                        scope.launch {
                            runCatching { api.getSectionStudents(secId) }.onSuccess { resp ->
                                if (resp.isSuccessful) sectionStudents = resp.body().orEmpty()
                            }
                        }
                    },
                    onManualMark = { sessId, stuId ->
                        scope.launch {
                            runCatching { api.markManual(ManualAttendanceRequest(sessId, stuId)) }.onSuccess {
                                runCatching { api.getSessionRoster(sessId) }.onSuccess { r ->
                                    if (r.isSuccessful && r.body() != null) roster = r.body()!!
                                }
                            }
                        }
                    },
                    onExportCsv = { sessId ->
                        scope.launch {
                            runCatching { api.exportSessionCsv(sessId) }.onSuccess { resp ->
                                if (resp.isSuccessful && resp.body() != null) {
                                    val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                                    val outFile = File(exportDir, "nishan_${sessId.take(8)}.csv")
                                    outFile.writeBytes(resp.body()!!.bytes())
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/csv"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Export Attendance CSV"))
                                }
                            }
                        }
                    },
                    onSignOut = ::signOut
                )
            }
        }
    }
}
