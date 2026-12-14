package com.dnc.ailang.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Query

interface ApiService {
    @POST("api/v1/auth/register")
    suspend fun register(@Body body: RegisterRequestDto): Response<UserDto>

    @POST("api/v1/auth/login")
    suspend fun login(@Body body: LoginRequestDto): Response<TokenResponseDto>

    @PUT("api/v1/users/fcm-token")
    suspend fun updateFcmToken(@Body body: FcmTokenRequestDto): Response<UserDto>

    @GET("api/v1/study/daily-plan")
    suspend fun getDailyPlan(): Response<List<DailyPlanItemDto>>

    @POST("api/v1/study/review")
    suspend fun submitReview(@Body body: ReviewRequestDto): Response<ReviewResponseDto>

    @POST("api/v1/sync/batch")
    suspend fun syncBatch(@Body body: BatchSyncRequestDto): Response<BatchSyncResponseDto>

    @GET("api/v1/assignments")
    suspend fun getAssignments(@Query("skill_type") skillType: String? = null): Response<List<AssignmentDto>>

    @POST("api/v1/submissions")
    suspend fun createSubmission(@Body body: SubmissionCreateDto): Response<SubmissionAcceptedDto>

    @GET("api/v1/submissions/me")
    suspend fun getMySubmissions(): Response<List<SubmissionDto>>
}
