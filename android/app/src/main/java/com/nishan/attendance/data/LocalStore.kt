package com.nishan.attendance.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

class LocalStore(context: Context) {
    private val gson = Gson()
    private val prefs: SharedPreferences = createEncryptedPrefs(context)

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            "nishan_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun getOrCreateDeviceId(): String {
        val existing = prefs.getString("device_id", null)
        if (!existing.isNullOrBlank()) return existing
        val created = "AND-${UUID.randomUUID().toString().uppercase().take(8)}"
        prefs.edit().putString("device_id", created).apply()
        return created
    }

    fun getBaseUrl(defaultUrl: String): String {
        return prefs.getString("base_url", null)?.takeIf { it.isNotBlank() } ?: defaultUrl
    }

    fun setBaseUrl(url: String) {
        val normalized = if (url.endsWith("/")) url else "$url/"
        prefs.edit().putString("base_url", normalized).apply()
    }

    var token: String?
        get() = prefs.getString("jwt_token", null)
        set(value) = prefs.edit().putString("jwt_token", value).apply()

    var role: String?
        get() = prefs.getString("user_role", null)
        set(value) = prefs.edit().putString("user_role", value).apply()

    var needsOnboarding: Boolean
        get() = prefs.getBoolean("needs_onboarding", false)
        set(value) = prefs.edit().putBoolean("needs_onboarding", value).apply()

    fun saveStudent(profile: StudentProfile) {
        prefs.edit().putString("student_profile", gson.toJson(profile)).apply()
    }

    fun getStudent(): StudentProfile? {
        val raw = prefs.getString("student_profile", null) ?: return null
        return runCatching { gson.fromJson(raw, StudentProfile::class.java) }.getOrNull()
    }

    fun saveTeacher(profile: TeacherProfile) {
        prefs.edit().putString("teacher_profile", gson.toJson(profile)).apply()
    }

    fun getTeacher(): TeacherProfile? {
        val raw = prefs.getString("teacher_profile", null) ?: return null
        return runCatching { gson.fromJson(raw, TeacherProfile::class.java) }.getOrNull()
    }

    fun savePrefill(prefill: GooglePrefill) {
        prefs.edit().putString("google_prefill", gson.toJson(prefill)).apply()
    }

    fun getPrefill(): GooglePrefill? {
        val raw = prefs.getString("google_prefill", null) ?: return null
        return runCatching { gson.fromJson(raw, GooglePrefill::class.java) }.getOrNull()
    }

    fun saveStudentHistory(items: List<StudentHistoryItem>) {
        prefs.edit().putString("cached_student_history", gson.toJson(items)).apply()
    }

    fun getCachedStudentHistory(): List<StudentHistoryItem> {
        val raw = prefs.getString("cached_student_history", null) ?: return emptyList()
        val type = object : TypeToken<List<StudentHistoryItem>>() {}.type
        return runCatching { gson.fromJson<List<StudentHistoryItem>>(raw, type) }.getOrDefault(emptyList())
    }

    fun saveTeacherRoster(sessionId: String, roster: SessionRosterResponse) {
        prefs.edit()
            .putString("cached_roster_id", sessionId)
            .putString("cached_roster_json", gson.toJson(roster))
            .apply()
    }

    fun getCachedTeacherRoster(sessionId: String): SessionRosterResponse? {
        if (prefs.getString("cached_roster_id", null) != sessionId) return null
        val raw = prefs.getString("cached_roster_json", null) ?: return null
        return runCatching { gson.fromJson(raw, SessionRosterResponse::class.java) }.getOrNull()
    }

    fun clearAuth() {
        prefs.edit()
            .remove("jwt_token")
            .remove("user_role")
            .remove("needs_onboarding")
            .remove("student_profile")
            .remove("teacher_profile")
            .remove("google_prefill")
            .apply()
    }
}
