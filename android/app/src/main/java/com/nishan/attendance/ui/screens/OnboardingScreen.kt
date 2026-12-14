package com.nishan.attendance.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nishan.attendance.data.GooglePrefill
import com.nishan.attendance.data.SectionItem
import com.nishan.attendance.ui.components.NishanLogoTile
import com.nishan.attendance.ui.theme.NishanColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    prefill: GooglePrefill,
    sections: List<SectionItem>,
    isLoading: Boolean,
    errorMessage: String?,
    onSubmit: (name: String, regNo: String, phone: String, sectionId: String, serialNo: Int) -> Unit,
    onSignOut: () -> Unit
) {
    var name by remember { mutableStateOf(prefill.name) }
    var regNo by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var serialText by remember { mutableStateOf("") }
    var selectedSection by remember(sections) { mutableStateOf(sections.firstOrNull()) }
    var dropdownExpanded by remember { mutableStateOf(false) }

    Scaffold(containerColor = NishanColors.BgSurface) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NishanLogoTile(size = 38.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Student Setup", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = NishanColors.TextPrimary)
                        Text("One-time profile registration", fontSize = 12.sp, color = NishanColors.TextMuted)
                    }
                }
                TextButton(onClick = onSignOut) {
                    Text("Sign Out", color = NishanColors.RedText)
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = NishanColors.CardWhite
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Full Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Locked to Google Sign-In Email
                    OutlinedTextField(
                        value = prefill.email,
                        onValueChange = {},
                        enabled = false,
                        label = { Text("Email ID (Google Verified)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = regNo,
                        onValueChange = { regNo = it },
                        label = { Text("Registration Number") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Phone Number (Unique)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    ExposedDropdownMenuBox(
                        expanded = dropdownExpanded,
                        onExpandedChange = { dropdownExpanded = !dropdownExpanded }
                    ) {
                        OutlinedTextField(
                            value = selectedSection?.code ?: "Select Section",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Section") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = dropdownExpanded,
                            onDismissRequest = { dropdownExpanded = false }
                        ) {
                            sections.forEach { sec ->
                                DropdownMenuItem(
                                    text = { Text(if (sec.department.isNotBlank()) "${sec.code} (${sec.department})" else sec.code) },
                                    onClick = {
                                        selectedSection = sec
                                        dropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = serialText,
                        onValueChange = { serialText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Class Serial Number") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Surface(shape = RoundedCornerShape(12.dp), color = NishanColors.RedBg) {
                    Text(
                        text = errorMessage,
                        color = NishanColors.RedText,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            val serialNum = serialText.toIntOrNull()
            val canSubmit = !isLoading &&
                name.isNotBlank() &&
                regNo.isNotBlank() &&
                phone.trim().length >= 6 &&
                selectedSection != null &&
                serialNum != null && serialNum > 0

            Button(
                onClick = {
                    selectedSection?.let { sec ->
                        onSubmit(name.trim(), regNo.trim(), phone.trim(), sec.id, serialNum ?: 1)
                    }
                },
                enabled = canSubmit,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NishanColors.PrimaryIndigo),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text("Save & Start Scanning", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}
