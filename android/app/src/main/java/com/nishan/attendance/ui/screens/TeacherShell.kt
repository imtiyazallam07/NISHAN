package com.nishan.attendance.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nishan.attendance.data.ActiveSessionInfo
import com.nishan.attendance.data.RosterRecordItem
import com.nishan.attendance.data.SectionStudentItem
import com.nishan.attendance.data.SessionRosterResponse
import com.nishan.attendance.data.TeacherProfile
import com.nishan.attendance.data.TeacherSessionSummary
import com.nishan.attendance.data.TeachingAssignmentItem
import com.nishan.attendance.ui.components.ConnectionDotPill
import com.nishan.attendance.ui.components.StatusChip
import com.nishan.attendance.ui.components.UserAvatar
import com.nishan.attendance.ui.theme.NishanColors
import kotlinx.coroutines.delay
import java.time.Instant

enum class TeacherTab { HOME, ROSTER, HISTORY }

@Composable
fun TeacherShell(
    teacher: TeacherProfile,
    isOnline: Boolean,
    assignments: List<TeachingAssignmentItem>,
    activeSession: ActiveSessionInfo?,
    roster: SessionRosterResponse?,
    sectionStudents: List<SectionStudentItem>,
    sessionsHistory: List<TeacherSessionSummary>,
    lastSyncedLabel: String,
    isBusy: Boolean,
    onStartSession: (assignmentId: String, durationMinutes: Int?) -> Unit,
    onStopSession: (sessionId: String) -> Unit,
    onRefreshRoster: () -> Unit,
    onLoadSectionStudents: (sectionId: String) -> Unit,
    onManualMark: (sessionId: String, studentId: String) -> Unit,
    onExportCsv: (sessionId: String) -> Unit,
    onSignOut: () -> Unit
) {
    var currentTab by remember { mutableStateOf(TeacherTab.HOME) }
    var showManualDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = NishanColors.BgSurface,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        UserAvatar(name = teacher.name, pictureUrl = teacher.pictureUrl, size = 40.dp)
                        Column {
                            Text(
                                text = "Good day, ${teacher.name.split(" ").first()}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = NishanColors.TextPrimary
                            )
                            Text(
                                text = "NODE #${teacher.codeHex} · VERIFIED WITH GOOGLE",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NishanColors.TextMuted
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = { currentTab = TeacherTab.HISTORY }) {
                            Icon(Icons.Outlined.History, contentDescription = "History", tint = NishanColors.PrimaryIndigo)
                        }
                        IconButton(onClick = onSignOut) {
                            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = "Sign Out", tint = NishanColors.TextPrimary)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(NishanColors.LavenderTint)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Saved on device",
                            color = NishanColors.PrimaryIndigo,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    ConnectionDotPill(isOnline = isOnline)
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                NavigationBarItem(
                    selected = currentTab == TeacherTab.HOME,
                    onClick = { currentTab = TeacherTab.HOME },
                    icon = { Icon(Icons.Outlined.Home, contentDescription = null) },
                    label = { Text("Home", fontWeight = FontWeight.SemiBold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = NishanColors.PrimaryIndigo,
                        selectedTextColor = NishanColors.PrimaryIndigo,
                        indicatorColor = NishanColors.LavenderTint
                    )
                )
                NavigationBarItem(
                    selected = currentTab == TeacherTab.ROSTER,
                    onClick = { currentTab = TeacherTab.ROSTER },
                    icon = { Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, contentDescription = null) },
                    label = { Text("Roster", fontWeight = FontWeight.SemiBold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = NishanColors.PrimaryIndigo,
                        selectedTextColor = NishanColors.PrimaryIndigo,
                        indicatorColor = NishanColors.LavenderTint
                    )
                )
                NavigationBarItem(
                    selected = currentTab == TeacherTab.HISTORY,
                    onClick = { currentTab = TeacherTab.HISTORY },
                    icon = { Icon(Icons.Outlined.History, contentDescription = null) },
                    label = { Text("History", fontWeight = FontWeight.SemiBold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = NishanColors.PrimaryIndigo,
                        selectedTextColor = NishanColors.PrimaryIndigo,
                        indicatorColor = NishanColors.LavenderTint
                    )
                )
            }
        }
    ) { padding ->
        when (currentTab) {
            TeacherTab.HOME -> TeacherHomeContent(
                modifier = Modifier.padding(padding),
                assignments = assignments,
                activeSession = activeSession,
                roster = roster,
                sessionsHistory = sessionsHistory,
                isBusy = isBusy,
                onStartSession = onStartSession,
                onStopSession = onStopSession,
                onOpenRoster = { currentTab = TeacherTab.ROSTER }
            )

            TeacherTab.ROSTER -> TeacherRosterContent(
                modifier = Modifier.padding(padding),
                isOnline = isOnline,
                activeSession = activeSession,
                roster = roster,
                lastSyncedLabel = lastSyncedLabel,
                onRefresh = onRefreshRoster,
                onOpenManualDialog = {
                    val activeAsg = assignments.firstOrNull { it.assignmentId == activeSession?.assignmentId }
                    activeAsg?.let { onLoadSectionStudents(it.sectionId) }
                    showManualDialog = true
                }
            )

            TeacherTab.HISTORY -> TeacherHistoryContent(
                modifier = Modifier.padding(padding),
                sessions = sessionsHistory,
                onExportCsv = onExportCsv
            )
        }
    }

    if (showManualDialog && activeSession != null) {
        val markedIds = roster?.records?.map { it.studentId }?.toSet().orEmpty()
        val unmarked = sectionStudents.filterNot { markedIds.contains(it.id) }
        AlertDialog(
            onDismissRequest = { showManualDialog = false },
            title = { Text("Mark Student Manually") },
            text = {
                if (unmarked.isEmpty()) {
                    Text("All enrolled students in ${activeSession.sectionCode} are already marked (or list is loading).")
                } else {
                    LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(unmarked, key = { it.id }) { stu ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = NishanColors.BgSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onManualMark(activeSession.sessionId, stu.id)
                                        showManualDialog = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(stu.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text("#${stu.classSerialNo} · ${stu.registrationNumber}", fontSize = 12.sp, color = NishanColors.TextMuted)
                                    }
                                    Text("Mark", color = NishanColors.PrimaryIndigo, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showManualDialog = false }) { Text("Close") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TeacherHomeContent(
    modifier: Modifier,
    assignments: List<TeachingAssignmentItem>,
    activeSession: ActiveSessionInfo?,
    roster: SessionRosterResponse?,
    sessionsHistory: List<TeacherSessionSummary>,
    isBusy: Boolean,
    onStartSession: (String, Int?) -> Unit,
    onStopSession: (String) -> Unit,
    onOpenRoster: () -> Unit
) {
    var selectedAssignment by remember(assignments) { mutableStateOf(assignments.firstOrNull()) }
    var dropdownOpen by remember { mutableStateOf(false) }
    var selectedDuration by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (activeSession == null) {
            // IDLE VIEW matching Teacher dashboard · idle.png
            Column {
                Text("Today's class", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = NishanColors.TextPrimary)
                Text("Set up your next attendance session.", fontSize = 13.sp, color = NishanColors.TextMuted)
            }

            Surface(shape = RoundedCornerShape(18.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("SESSION CONTROL", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = NishanColors.TextMuted)
                            Text("Ready when you are", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NishanColors.TextPrimary)
                        }
                        StatusChip("IDLE", NishanColors.PrimaryIndigo, NishanColors.LavenderTint)
                    }

                    Text("COURSE & SECTION", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = NishanColors.TextMuted)
                    ExposedDropdownMenuBox(
                        expanded = dropdownOpen,
                        onExpandedChange = { dropdownOpen = !dropdownOpen }
                    ) {
                        OutlinedTextField(
                            value = selectedAssignment?.let { "${it.subjectCode} · ${it.sectionCode} (${it.subjectName})" }
                                ?: "No courses assigned",
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownOpen) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = dropdownOpen, onDismissRequest = { dropdownOpen = false }) {
                            assignments.forEach { asg ->
                                DropdownMenuItem(
                                    text = { Text("${asg.subjectCode} · ${asg.sectionCode} (${asg.totalStudents} students)") },
                                    onClick = {
                                        selectedAssignment = asg
                                        dropdownOpen = false
                                    }
                                )
                            }
                        }
                    }

                    Text("AUTO-STOP TIMER", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = NishanColors.TextMuted)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(5 to "5 min", 15 to "15 min", null to "Manual").forEach { (mins, label) ->
                            val selected = selectedDuration == mins
                            OutlinedButton(
                                onClick = { selectedDuration = mins },
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, if (selected) NishanColors.PrimaryIndigo else NishanColors.BorderLight),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (selected) NishanColors.PrimaryIndigo else Color.White,
                                    contentColor = if (selected) Color.White else NishanColors.TextPrimary
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    Button(
                        onClick = { selectedAssignment?.let { onStartSession(it.assignmentId, selectedDuration) } },
                        enabled = !isBusy && selectedAssignment != null,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NishanColors.PrimaryIndigo),
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Start attendance", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }

            Surface(shape = RoundedCornerShape(16.dp), color = NishanColors.LavenderTint, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("READY FOR YOUR CLASS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = NishanColors.PrimaryIndigo)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Student scans will sync automatically when a session starts.",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = NishanColors.HeroMidnight
                    )
                }
            }

            val totalCheckedIn = sessionsHistory.sumOf { it.presentCount }
            Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(18.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("SESSIONS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = NishanColors.TextMuted)
                        Text("%02d".format(sessionsHistory.size), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Recorded", fontSize = 12.sp, color = NishanColors.TextMuted)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("STUDENTS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = NishanColors.TextMuted)
                        Text("$totalCheckedIn", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Checked in", fontSize = 12.sp, color = NishanColors.TextMuted)
                    }
                }
            }
        } else {
            // LIVE VIEW matching Teacher dashboard · live.png
            var elapsedSec by remember(activeSession.sessionId) { mutableLongStateOf(0L) }
            LaunchedEffect(activeSession.sessionId) {
                val startEpoch = runCatching { Instant.parse(activeSession.startsAt).epochSecond }
                    .getOrElse { Instant.now().epochSecond }
                while (true) {
                    elapsedSec = (Instant.now().epochSecond - startEpoch).coerceAtLeast(0L)
                    delay(1000)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatusChip("● LIVE", NishanColors.GreenText, NishanColors.GreenBg)
                Text(
                    text = "${activeSession.subjectCode} · ${activeSession.sectionCode}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = NishanColors.TextPrimary
                )
            }

            Surface(shape = RoundedCornerShape(18.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("SESSION IN PROGRESS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = NishanColors.TextMuted)
                    val hh = elapsedSec / 3600
                    val mm = (elapsedSec % 3600) / 60
                    val ss = elapsedSec % 60
                    Text(
                        text = "%02d:%02d:%02d".format(hh, mm, ss),
                        fontSize = 36.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace,
                        color = NishanColors.HeroMidnight
                    )

                    val present = roster?.totalPresent ?: 0
                    val enrolled = roster?.totalEnrolled ?: 0
                    val pct = if (enrolled > 0) (present * 100) / enrolled else 0
                    Surface(shape = RoundedCornerShape(14.dp), color = NishanColors.GreenBg, modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White)
                                    .padding(10.dp)
                            ) {
                                Text("PRESENT", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = NishanColors.GreenText)
                                Text("$present", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White)
                                    .padding(10.dp)
                            ) {
                                Text("OF $enrolled STUDENTS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = NishanColors.TextMuted)
                                Text("$pct%", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }

                    Button(
                        onClick = { onStopSession(activeSession.sessionId) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NishanColors.RedButton),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Icon(Icons.Outlined.Stop, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Stop attendance", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }

            Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Recent check-ins", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(
                            text = "View roster >",
                            color = NishanColors.PrimaryIndigo,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            modifier = Modifier.clickable { onOpenRoster() }
                        )
                    }
                    val recent = roster?.records?.take(3).orEmpty()
                    if (recent.isEmpty()) {
                        Text("Waiting for students to scan...", fontSize = 13.sp, color = NishanColors.TextMuted)
                    } else {
                        recent.forEach { rec ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    UserAvatar(name = rec.name, pictureUrl = null, size = 34.dp)
                                    Column {
                                        Text(rec.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        Text(if (rec.manualOverride) "Marked manually" else "Scanned ${rec.delaySeconds}s delay", fontSize = 11.sp, color = NishanColors.TextMuted)
                                    }
                                }
                                Text(rec.markedAt.takeLast(9).take(5), fontSize = 12.sp, color = NishanColors.TextMuted)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeacherRosterContent(
    modifier: Modifier,
    isOnline: Boolean,
    activeSession: ActiveSessionInfo?,
    roster: SessionRosterResponse?,
    lastSyncedLabel: String,
    onRefresh: () -> Unit,
    onOpenManualDialog: () -> Unit
) {
    var query by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Live roster", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = activeSession?.let { "${it.subjectCode} · ${it.sectionCode}" } ?: "No active session",
                    fontSize = 13.sp,
                    color = NishanColors.TextMuted
                )
            }
            if (activeSession != null) {
                StatusChip("● LIVE", NishanColors.GreenText, NishanColors.GreenBg)
            }
        }

        if (!isOnline) {
            Surface(shape = RoundedCornerShape(12.dp), color = NishanColors.AmberBg, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "● Offline · your saved roster is ready",
                    color = NishanColors.AmberText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            placeholder = { Text("Search name or registration no.") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        if (activeSession != null) {
            Button(
                onClick = onOpenManualDialog,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NishanColors.PrimaryIndigo),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Mark student", fontWeight = FontWeight.Bold)
            }
        }

        val filtered = roster?.records?.filter {
            query.isBlank() || it.name.contains(query, ignoreCase = true) || it.registrationNumber.contains(query, ignoreCase = true)
        }.orEmpty()

        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("PRESENT", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = NishanColors.TextMuted)
                    Text("${roster?.totalPresent ?: 0} students", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = NishanColors.PrimaryIndigo)
                }
                Spacer(Modifier.height(8.dp))
                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (activeSession == null) "Start a session on Home to view check-ins." else "No check-ins yet.",
                            color = NishanColors.TextMuted,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(filtered, key = { it.attendanceId }) { rec ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(0.5.dp, NishanColors.BorderLight, RoundedCornerShape(10.dp))
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rec.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text(
                                        text = "${rec.codeHex} · #${rec.classSerialNo} · ${rec.markedAt.takeLast(9).take(5)}",
                                        fontSize = 11.sp,
                                        color = NishanColors.TextMuted
                                    )
                                }
                                if (rec.manualOverride) {
                                    StatusChip("MANUAL", Color.White, NishanColors.AmberSolid)
                                } else {
                                    Text("${rec.delaySeconds}s", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NishanColors.TextMuted)
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(lastSyncedLabel, fontSize = 11.sp, color = NishanColors.TextMuted)
            Text(
                text = "Refresh",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = NishanColors.PrimaryIndigo,
                modifier = Modifier.clickable { onRefresh() }
            )
        }
    }
}

@Composable
private fun TeacherHistoryContent(
    modifier: Modifier,
    sessions: List<TeacherSessionSummary>,
    onExportCsv: (String) -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            Text("Session history", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text("Review attendance and share a CSV export.", fontSize = 13.sp, color = NishanColors.TextMuted)
        }

        val totalPresent = sessions.sumOf { it.presentCount }
        Surface(shape = RoundedCornerShape(16.dp), color = NishanColors.PrimaryIndigo, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(18.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("TOTAL SESSIONS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFFC7D2FE))
                    Text("${sessions.size} sessions", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
                Column {
                    Text("STUDENTS PRESENT", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFFC7D2FE))
                    Text("$totalPresent", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
            }
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(sessions, key = { it.sessionId }) { item ->
                Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text("${item.subjectCode} · ${item.sectionCode}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text(item.startsAt.take(16).replace("T", " "), fontSize = 12.sp, color = NishanColors.TextMuted)
                            }
                            StatusChip(
                                text = if (item.isActive) "LIVE" else "✓ CLOSED",
                                textColor = NishanColors.GreenText,
                                bgColor = NishanColors.GreenBg
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${item.presentCount} / ${item.totalEnrolled} present", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = NishanColors.BgSurface,
                                modifier = Modifier.clickable { onExportCsv(item.sessionId) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Outlined.ArrowDownward, contentDescription = null, tint = NishanColors.PrimaryIndigo, modifier = Modifier.size(16.dp))
                                    Text("Export CSV", color = NishanColors.PrimaryIndigo, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
