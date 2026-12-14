package com.nishan.attendance.data

import com.google.gson.Gson
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface NishanApi {
    @GET("health")
    suspend fun health(): Response<HealthResponse>

    @POST("api/v1/auth/google")
    suspend fun authGoogle(@Body body: GoogleAuthRequest): Response<AuthResponse>

    @GET("api/v1/sections")
    suspend fun getSections(): Response<List<SectionItem>>

    @POST("api/v1/student/onboarding")
    suspend fun completeOnboarding(@Body body: StudentOnboardingRequest): Response<AuthResponse>

    @POST("api/v1/attendance/mark")
    suspend fun markAttendance(@Body body: MarkAttendanceRequest): Response<MarkSuccessResponse>

    @GET("api/v1/student/history")
    suspend fun getStudentHistory(): Response<List<StudentHistoryItem>>

    @GET("api/v1/teacher/assignments")
    suspend fun getTeacherAssignments(): Response<TeacherAssignmentsResponse>

    @POST("api/v1/sessions/start")
    suspend fun startSession(@Body body: StartSessionRequest): Response<StartSessionResponse>

    @POST("api/v1/sessions/stop")
    suspend fun stopSession(@Body body: StopSessionRequest): Response<StopSessionResponse>

    @GET("api/v1/attendance/session/{session_id}")
    suspend fun getSessionRoster(
        @Path("session_id") sessionId: String,
        @Query("after") after: String? = null
    ): Response<SessionRosterResponse>

    @GET("api/v1/teacher/section-students/{section_id}")
    suspend fun getSectionStudents(@Path("section_id") sectionId: String): Response<List<SectionStudentItem>>

    @POST("api/v1/attendance/manual")
    suspend fun markManual(@Body body: ManualAttendanceRequest): Response<ResponseBody>

    @GET("api/v1/teacher/sessions")
    suspend fun getTeacherSessions(): Response<List<TeacherSessionSummary>>

    @GET("api/v1/attendance/session/{session_id}/export")
    suspend fun exportSessionCsv(@Path("session_id") sessionId: String): Response<ResponseBody>
}

object ApiFactory {
    private val gson = Gson()

    fun create(baseUrl: String, store: LocalStore): NishanApi {
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val reqBuilder = chain.request().newBuilder()
                store.token?.let { tok ->
                    reqBuilder.addHeader("Authorization", "Bearer $tok")
                }
                chain.proceed(reqBuilder.build())
            }
            .build()

        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(NishanApi::class.java)
    }

    fun parseError(response: Response<*>): ApiErrorResponse {
        val raw = response.errorBody()?.string().orEmpty()
        return runCatching { gson.fromJson(raw, ApiErrorResponse::class.java) }
            .getOrNull()
            ?: ApiErrorResponse("rejected", "HTTP_${response.code()}", "Request failed (${response.code()}).")
    }
}
