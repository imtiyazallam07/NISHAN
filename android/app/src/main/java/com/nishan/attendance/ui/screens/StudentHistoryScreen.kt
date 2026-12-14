package com.nishan.attendance.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nishan.attendance.data.StudentHistoryItem
import com.nishan.attendance.ui.components.StatusChip
import com.nishan.attendance.ui.theme.NishanColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentHistoryScreen(
    items: List<StudentHistoryItem>,
    onBack: () -> Unit
) {
    Scaffold(
        containerColor = NishanColors.BgSurface,
        topBar = {
            TopAppBar(
                title = { Text("Attendance History", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
            )
        }
    ) { padding ->
        if (items.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("No check-ins recorded yet.", color = NishanColors.TextMuted, fontSize = 15.sp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(items, key = { it.attendanceId }) { item ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${item.subjectCode} · ${item.section}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = NishanColors.TextPrimary
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = "${item.teacherName} (#${item.teacherCodeHex})",
                                    fontSize = 13.sp,
                                    color = NishanColors.TextMuted
                                )
                                Text(
                                    text = item.markedAt.take(19).replace("T", " "),
                                    fontSize = 12.sp,
                                    color = NishanColors.TextMuted
                                )
                            }
                            StatusChip(
                                text = if (item.manualOverride) "MANUAL" else "MARKED",
                                textColor = if (item.manualOverride) NishanColors.AmberText else NishanColors.GreenText,
                                bgColor = if (item.manualOverride) NishanColors.AmberBg else NishanColors.GreenBg
                            )
                        }
                    }
                }
            }
        }
    }
}
