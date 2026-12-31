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

    @POST("api/v1/auth/forgot-password")
    suspend fun forgotPassword(@Body body: ForgotPasswordRequestDto): Response<MessageResponseDto>

    @POST("api/v1/auth/verify-otp")
    suspend fun verifyResetOtp(@Body body: VerifyOtpRequestDto): Response<MessageResponseDto>

    @POST("api/v1/auth/reset-password")
    suspend fun resetPassword(@Body body: ResetPasswordRequestDto): Response<MessageResponseDto>

    @GET("api/v1/auth/me")
    suspend fun getMe(): Response<UserDto>

    @PUT("api/v1/users/profile")
    suspend fun updateProfile(@Body body: UserProfileUpdateDto): Response<UserDto>

    @GET("api/v1/users/recommendations")
    suspend fun getUserRecommendations(): Response<UserRecommendationsDto>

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

    @PUT("api/v1/admin/assignments/{assignment_id}")
    suspend fun updateAdminAssignment(
        @Path("assignment_id") assignmentId: String,
        @Body body: AssignmentUpdateDto,
    ): Response<AssignmentDto>

    @DELETE("api/v1/admin/assignments/{assignment_id}")
    suspend fun deleteAdminAssignment(@Path("assignment_id") assignmentId: String): Response<Unit>

    @GET("api/v1/placement/test")
    suspend fun getPlacementTest(): Response<List<PlacementQuestionDto>>

    @POST("api/v1/placement/submit")
    suspend fun submitPlacementTest(@Body body: PlacementSubmitRequestDto): Response<PlacementResultDto>

    @GET("api/v1/placement/me")
    suspend fun getMyPlacementResult(): Response<PlacementResultDto>

    @GET("api/v1/admin/placement-results")
    suspend fun getAdminPlacementResults(): Response<List<PlacementAdminRecordDto>>

    @PUT("api/v1/admin/placement-results/{submission_id}/adjust")
    suspend fun adjustPlacementResult(
        @Path("submission_id") submissionId: String,
        @Body body: PlacementAdjustRequestDto,
    ): Response<PlacementAdminRecordDto>

    @POST("api/v1/admin/learning-items")
    suspend fun createAdminLearningItem(@Body body: LearningItemCreateDto): Response<LearningItemDto>

    @PUT("api/v1/admin/learning-items/{item_id}")
    suspend fun updateAdminLearningItem(
        @Path("item_id") itemId: String,
        @Body body: LearningItemUpdateDto,
    ): Response<LearningItemDto>

    @DELETE("api/v1/admin/learning-items/{item_id}")
    suspend fun deleteAdminLearningItem(@Path("item_id") itemId: String): Response<Unit>

    @GET("api/v1/admin/users")
    suspend fun getAdminUsers(): Response<List<UserDto>>

    @POST("api/v1/admin/users")
    suspend fun createAdminUser(@Body body: UserAdminCreateDto): Response<UserDto>

    @PUT("api/v1/admin/users/{user_id}")
    suspend fun updateAdminUser(
        @Path("user_id") userId: String,
        @Body body: UserAdminUpdateDto,
    ): Response<UserDto>
}
