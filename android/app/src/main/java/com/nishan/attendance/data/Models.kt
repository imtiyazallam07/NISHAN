package com.nishan.attendance.data

import com.google.gson.annotations.SerializedName

data class HealthResponse(
    val status: String,
    val service: String,
    @SerializedName("server_epoch") val serverEpoch: Long
)

data class GoogleAuthRequest(
    @SerializedName("id_token") val idToken: String,
    @SerializedName("device_id") val deviceId: String
)

data class GooglePrefill(
    val name: String,
    val email: String,
    @SerializedName("picture_url") val pictureUrl: String?
)

data class TeacherProfile(
    val id: Int,
    @SerializedName("code_hex") val codeHex: String,
    val name: String,
    val email: String,
    @SerializedName("picture_url") val pictureUrl: String?
)

data class StudentProfile(
    val id: String,
    val name: String,
    val email: String,
    @SerializedName("registration_number") val registrationNumber: String,
    @SerializedName("phone_number") val phoneNumber: String,
    @SerializedName("section_id") val sectionId: String,
    @SerializedName("section_code") val sectionCode: String,
    @SerializedName("class_serial_no") val classSerialNo: Int,
    @SerializedName("picture_url") val pictureUrl: String?,
    @SerializedName("bound_device_id") val boundDeviceId: String?
)

data class AuthResponse(
    val role: String,
    @SerializedName("needs_onboarding") val needsOnboarding: Boolean,
    val token: String,
    val prefill: GooglePrefill?,
    val teacher: TeacherProfile?,
    val student: StudentProfile?
)

data class SectionItem(
    val id: String,
    val code: String,
    val department: String,
    val semester: Int
)

data class StudentOnboardingRequest(
    val name: String,
    @SerializedName("registration_number") val registrationNumber: String,
    @SerializedName("phone_number") val phoneNumber: String,
    @SerializedName("section_id") val sectionId: String,
    @SerializedName("class_serial_no") val classSerialNo: Int,
    @SerializedName("device_id") val deviceId: String
)

data class MarkAttendanceRequest(
    val code: String,
    @SerializedName("device_id") val deviceId: String
)

data class MarkSuccessResponse(
    val status: String,
    @SerializedName("attendance_id") val attendanceId: String,
    @SerializedName("session_id") val sessionId: String,
    @SerializedName("teacher_id") val teacherId: Int,
    @SerializedName("teacher_label") val teacherLabel: String,
    val section: String,
    val subject: String,
    @SerializedName("subject_name") val subjectName: String,
    @SerializedName("student_id") val studentId: String,
    @SerializedName("registration_number") val registrationNumber: String,
    val code: String,
    @SerializedName("barcode_epoch") val barcodeEpoch: Long,
    @SerializedName("server_epoch") val serverEpoch: Long,
    @SerializedName("delay_seconds") val delaySeconds: Int,
    @SerializedName("marked_at") val markedAt: String
)

data class ApiErrorResponse(
    val status: String?,
    val error: String?,
    val message: String?
)

data class StudentHistoryItem(
    @SerializedName("attendance_id") val attendanceId: String,
    @SerializedName("session_id") val sessionId: String,
    val section: String,
    @SerializedName("subject_code") val subjectCode: String,
    @SerializedName("subject_name") val subjectName: String,
    @SerializedName("teacher_code_hex") val teacherCodeHex: String,
    @SerializedName("teacher_name") val teacherName: String,
    @SerializedName("manual_override") val manualOverride: Boolean,
    @SerializedName("delay_seconds") val delaySeconds: Int,
    @SerializedName("marked_at") val markedAt: String
)

data class TeachingAssignmentItem(
    @SerializedName("assignment_id") val assignmentId: String,
    @SerializedName("section_id") val sectionId: String,
    @SerializedName("section_code") val sectionCode: String,
    @SerializedName("subject_id") val subjectId: String,
    @SerializedName("subject_code") val subjectCode: String,
    @SerializedName("subject_name") val subjectName: String,
    @SerializedName("total_students") val totalStudents: Int
)

data class ActiveSessionInfo(
    @SerializedName("session_id") val sessionId: String,
    @SerializedName("assignment_id") val assignmentId: String,
    @SerializedName("section_code") val sectionCode: String,
    @SerializedName("subject_code") val subjectCode: String,
    @SerializedName("subject_name") val subjectName: String,
    @SerializedName("starts_at") val startsAt: String,
    @SerializedName("ends_at") val endsAt: String?
)

data class TeacherAssignmentsResponse(
    val assignments: List<TeachingAssignmentItem>,
    @SerializedName("active_session") val activeSession: ActiveSessionInfo?
)

data class StartSessionRequest(
    @SerializedName("assignment_id") val assignmentId: String,
    @SerializedName("duration_minutes") val durationMinutes: Int?
)

data class StartSessionResponse(
    @SerializedName("session_id") val sessionId: String,
    @SerializedName("assignment_id") val assignmentId: String,
    @SerializedName("section_code") val sectionCode: String,
    @SerializedName("subject_code") val subjectCode: String,
    @SerializedName("subject_name") val subjectName: String,
    @SerializedName("starts_at") val startsAt: String,
    @SerializedName("ends_at") val endsAt: String?,
    @SerializedName("is_active") val isActive: Boolean
)

data class StopSessionRequest(
    @SerializedName("session_id") val sessionId: String
)

data class StopSessionResponse(
    @SerializedName("session_id") val sessionId: String,
    @SerializedName("is_active") val isActive: Boolean,
    @SerializedName("ends_at") val endsAt: String
)

data class RosterRecordItem(
    @SerializedName("attendance_id") val attendanceId: String,
    @SerializedName("student_id") val studentId: String,
    val name: String,
    @SerializedName("registration_number") val registrationNumber: String,
    @SerializedName("class_serial_no") val classSerialNo: Int,
    @SerializedName("code_hex") val codeHex: String,
    @SerializedName("manual_override") val manualOverride: Boolean,
    @SerializedName("delay_seconds") val delaySeconds: Int,
    @SerializedName("marked_at") val markedAt: String
)

data class SessionRosterResponse(
    @SerializedName("session_id") val sessionId: String,
    @SerializedName("is_active") val isActive: Boolean,
    @SerializedName("total_enrolled") val totalEnrolled: Int,
    @SerializedName("total_present") val totalPresent: Int,
    val records: List<RosterRecordItem>
)

data class SectionStudentItem(
    val id: String,
    val name: String,
    @SerializedName("registration_number") val registrationNumber: String,
    @SerializedName("class_serial_no") val classSerialNo: Int
)

data class ManualAttendanceRequest(
    @SerializedName("session_id") val sessionId: String,
    @SerializedName("student_id") val studentId: String
)

data class TeacherSessionSummary(
    @SerializedName("session_id") val sessionId: String,
    @SerializedName("section_code") val sectionCode: String,
    @SerializedName("subject_code") val subjectCode: String,
    @SerializedName("subject_name") val subjectName: String,
    @SerializedName("is_active") val isActive: Boolean,
    @SerializedName("present_count") val presentCount: Int,
    @SerializedName("total_enrolled") val totalEnrolled: Int,
    @SerializedName("starts_at") val startsAt: String,
    @SerializedName("ends_at") val endsAt: String?
)
