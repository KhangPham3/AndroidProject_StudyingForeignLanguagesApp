package com.dnc.ailang.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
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

    @GET("api/v1/learning-items")
    suspend fun getLearningItems(): Response<List<LearningItemDto>>

    @GET("api/v1/admin/analytics/agreement")
    suspend fun getAgreementAnalytics(): Response<AgreementAnalyticsDto>

    @GET("api/v1/admin/submissions")
    suspend fun getAdminSubmissions(@Query("status") status: String? = "AI_PROCESSED"): Response<List<SubmissionDto>>

    @PUT("api/v1/admin/submissions/{submission_id}/approve")
    suspend fun approveSubmission(
        @Path("submission_id") submissionId: String,
        @Body body: ApproveSubmissionRequestDto,
    ): Response<SubmissionDto>

    @POST("api/v1/admin/assignments")
    suspend fun createAdminAssignment(@Body body: AssignmentCreateDto): Response<AssignmentDto>

    @DELETE("api/v1/admin/assignments/{assignment_id}")
    suspend fun deleteAdminAssignment(@Path("assignment_id") assignmentId: String): Response<Unit>

    @POST("api/v1/admin/learning-items")
    suspend fun createAdminLearningItem(@Body body: LearningItemCreateDto): Response<LearningItemDto>

    @DELETE("api/v1/admin/learning-items/{item_id}")
    suspend fun deleteAdminLearningItem(@Path("item_id") itemId: String): Response<Unit>

    @GET("api/v1/admin/users")
    suspend fun getAdminUsers(): Response<List<UserDto>>

    @PUT("api/v1/admin/users/{user_id}")
    suspend fun updateAdminUser(
        @Path("user_id") userId: String,
        @Body body: UserAdminUpdateDto,
    ): Response<UserDto>
}
