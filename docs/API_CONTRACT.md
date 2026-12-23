# API & WebSocket Contract (Single Source of Truth)

> **Version:** 1.0 (Locked in Phase 1 — `T1.3`)  
> **Scope:** Đồng bộ 100% giữa `database/init_database.sql` (PostgreSQL 16), `backend-server` (FastAPI + Pydantic v2), `android-client` (Kotlin Retrofit2/Room/OkHttp) và `admin-portal` (Streamlit).  
> **Base URL (REST):** `/api/v1` — Xác thực: `Authorization: Bearer <JWT>`  
> **Base URL (WebSocket):** `/ws/v1` — Xác thực: query param `?token=<JWT>`

---

## 1. Enums Bắt buộc (Consistent Across All 3 Subsystems)

| Enum | Values |
| :--- | :--- |
| `UserRole` (`user_role`) | `LEARNER`, `LECTURER`, `ADMIN` *(ADMIN kế thừa toàn bộ quyền LECTURER)* |
| `SkillType` (`skill_type`) | `SPEAKING`, `LISTENING`, `READING`, `WRITING` |
| `SubmissionStatus` (`submission_status`) | `SUBMITTED`, `AI_PROCESSED`, `ADMIN_APPROVED` |
| `ReviewRating` | `1` (Again), `2` (Hard), `3` (Good), `4` (Easy) |
| `PhonemeColor` | `GREEN` (`gop >= -0.8`), `YELLOW` (`-1.8 <= gop < -0.8`), `RED` (`gop < -1.8`, `is_error = true`) |

---

## 2. Schema Mapping Matrix (8 Core Tables)

| Table (`init_database.sql`) | Key Columns (snake_case SQL & JSON) | Kotlin Room / DTO Field |
| :--- | :--- | :--- |
| `users` | `user_id`, `username`, `email`, `password_hash`, `full_name`, `birth_date`, `age`, `gender`, `occupation`, `target_level`, `learning_goal`, `role`, `current_level`, `fcm_token`, `is_active`, `created_at` | `userId`, `username`, `email`, `fullName`, `birthDate`, `age`, `gender`, `occupation`, `targetLevels`, `learningGoals`, `role`, `currentLevel`, `fcmToken`, `isActive` |
| `learning_items` | `item_id`, `content_text`, `ipa_transcription`, `sample_audio_url`, `difficulty_level`, `topic_tag`, `created_at` | `itemId`, `contentText`, `ipaTranscription`, `sampleAudioUrl`, `difficultyLevel`, `topicTag` |
| `user_memory_states` | `state_id`, `user_id`, `item_id`, `difficulty`, `stability`, `retrievability`, `due_date`, `fsrs_weights` (21 floats), `updated_at` | `stateId`, `userId`, `itemId`, `difficulty`, `stability`, `retrievability`, `dueDate`, `fsrsWeights` / `fsrsWeightsJson`, `updatedAt` |
| `review_logs` | `log_id`, `state_id`, `user_id`, `rating` (`1..4`), `elapsed_days`, `reviewed_at` | `logId`, `stateId`, `userId`, `itemId`, `rating`, `elapsedDays`, `reviewedAt`, `isSynced` (Room only) |
| `assignments` | `assignment_id`, `created_by`, `skill_type`, `title`, `content_prompt`, `media_url`, `reference_answers` (JSONB), `created_at` | `assignmentId`, `createdBy`, `skillType`, `title`, `contentPrompt`, `mediaUrl`, `referenceAnswers` |
| `submissions` | `submission_id`, `user_id`, `assignment_id`, `student_answer`, `ai_score`, `ai_feedback` (JSONB), `lecturer_score`, `lecturer_feedback`, `reviewed_by`, `final_score`, `status`, `inter_rater_agreement`, `submitted_at`, `approved_at` | `submissionId`, `userId`, `assignmentId`, `studentAnswer`, `aiScore`, `aiFeedback`, `lecturerScore`, `lecturerFeedback`, `reviewedBy`, `finalScore`, `status`, `interRaterAgreement`, `submittedAt`, `approvedAt`, `isSynced` (Room only) |
| `speech_assessments` | `assessment_id`, `submission_id`, `user_id`, `item_id`, `accuracy_score`, `fluency_score`, `completeness_score`, `prosody_score`, `overall_score`, `created_at` | WS `scores`: `accuracy`, `fluency`, `completeness`, `prosody`, `overall` |
| `phoneme_diagnostics` | `diagnostic_id`, `assessment_id`, `word_text`, `expected_phoneme`, `actual_phoneme`, `gop_score`, `start_ts`, `end_ts`, `is_error` | WS `phonemes[]`: `word`, `expected`, `actual`, `gop`, `start_ts`, `end_ts`, `color`, `is_error` |

---

## 3. RESTful API Endpoints (`/api/v1`)

### 3.1. Health & Auth / Users
| Method & Path | Role | Request Body | Response Status & Payload |
| :--- | :--- | :--- | :--- |
| `GET /health` | Public | — | `200`: `{"status": "ok", "mock_ai": "true"\|"false"}` |
| `POST /api/v1/auth/register` | Public | `{"username", "email", "password", "full_name", "current_level": "A1"}` | `201`: `UserOut` (`409` if duplicate username/email) |
| `POST /api/v1/auth/login` | Public | `{"username" \| "email", "password"}` | `200`: `{"access_token", "token_type": "bearer", "user": UserOut}` (`401`/`403`) |
| `GET /api/v1/auth/me` | Any Auth | — | `200`: `UserOut` |
| `PUT /api/v1/users/profile` | Any Auth | `{"full_name"?, "birth_date"?, "gender"?, "occupation"?, "target_levels"?, "learning_goals"?}` *(tuổi tự tính từ `birth_date`)* | `200`: `UserOut` |
| `GET /api/v1/users/recommendations` | Any Auth | — | `200`: `UserRecommendationsOut` (AI roadmap + assignment IDs) |
| `PUT /api/v1/users/fcm-token` | Any Auth | `{"fcm_token": "..."}` | `200`: `UserOut` |

### 3.2. FSRS v6 Study & Offline-First Sync
| Method & Path | Role | Request Body | Response Status & Payload |
| :--- | :--- | :--- | :--- |
| `GET /api/v1/study/daily-plan` | Any Auth | — | `200`: `[{"item": LearningItemOut, "memory_state": MemoryStateOut \| null}]` |
| `POST /api/v1/study/review` | Any Auth | `{"item_id": UUID, "rating": 1..4, "reviewed_at"?: ISO8601}` | `200`: `{"log_id", "state_id", "item_id", "rating", "difficulty", "stability", "retrievability", "due_date", "elapsed_days", "fsrs_weights": [21 floats]}` |
| `POST /api/v1/sync/batch` | Any Auth | `{"review_logs": [{"log_id", "item_id", "rating", "elapsed_days", "reviewed_at"}], "submissions": [{"submission_id", "assignment_id", "student_answer", "submitted_at"}]}` | `200`: `{"synced_log_ids": [UUID], "synced_submission_ids": [UUID], "updated_states": [MemoryStateOut]}` *(Idempotent; dispatches Celery grading for newly synced submissions)* |

### 3.3. Learning Items, Assignments & Submissions
| Method & Path | Role | Request Body / Params | Response Status & Payload |
| :--- | :--- | :--- | :--- |
| `GET /api/v1/learning-items` | Any Auth | `?difficulty_level=&topic_tag=` | `200`: `[LearningItemOut]` |
| `GET /api/v1/assignments` | Any Auth | `?skill_type=SPEAKING\|LISTENING\|READING\|WRITING` | `200`: `[AssignmentOut]` |
| `POST /api/v1/submissions` | Any Auth | `{"assignment_id": UUID, "student_answer": "..."}` | **`202 Accepted`**: `{"submission_id": UUID, "status": "SUBMITTED", "message": "..."}` *(Dispatches Celery `grade_submission_task`)* |
| `GET /api/v1/submissions/me` | Any Auth | — | `200`: `[SubmissionOut]` |

### 3.4. Lecturer & Admin Portal (`/api/v1/admin/*`)
| Method & Path | Role | Request Body / Params | Response Status & Payload |
| :--- | :--- | :--- | :--- |
| `POST /api/v1/admin/learning-items` | `LECTURER`, `ADMIN` | `{"content_text", "ipa_transcription", "sample_audio_url"?, "difficulty_level", "topic_tag"}` | `201`: `LearningItemOut` |
| `PUT /api/v1/admin/learning-items/{item_id}` | `LECTURER`, `ADMIN` | Partial fields | `200`: `LearningItemOut` |
| `DELETE /api/v1/admin/learning-items/{item_id}` | `LECTURER`, `ADMIN` | — | `204 No Content` |
| `POST /api/v1/admin/assignments` | `LECTURER`, `ADMIN` | `{"skill_type", "title", "content_prompt", "media_url"?, "reference_answers": {}}` | `201`: `AssignmentOut` |
| `PUT /api/v1/admin/assignments/{assignment_id}` | `LECTURER`, `ADMIN` | Partial fields | `200`: `AssignmentOut` |
| `DELETE /api/v1/admin/assignments/{assignment_id}` | `LECTURER`, `ADMIN` | — | `204 No Content` |
| `GET /api/v1/admin/submissions` | `LECTURER`, `ADMIN` | `?status=AI_PROCESSED\|SUBMITTED\|ADMIN_APPROVED` | `200`: `[SubmissionOut]` |
| `PUT /api/v1/admin/submissions/{submission_id}/approve` | `LECTURER`, `ADMIN` | `{"lecturer_score": 0..100, "lecturer_feedback": "..."}` | `200`: `SubmissionOut` *(Sets `final_score = lecturer_score`, `inter_rater_agreement = abs(ai_score - lecturer_score)`, `status = ADMIN_APPROVED`, triggers FCM / log fallback)* |
| `GET /api/v1/admin/analytics/agreement` | `LECTURER`, `ADMIN` | — | `200`: `{"total_approved", "mean_absolute_error", "mean_signed_bias", "agreement_rate_percent", "threshold_points": 15.0}` |
| `GET /api/v1/admin/users` | `ADMIN` only | — | `200`: `[UserOut]` |
| `PUT /api/v1/admin/users/{user_id}` | `ADMIN` only | `{"role"?, "current_level"?, "is_active"?}` | `200`: `UserOut` |

---

## 4. Real-Time Speech Assessment WebSocket Contract

- **Flashcard URL:** `WS /ws/v1/speech/assess/{item_id}?token=<JWT>`
- **Speaking Assignment (Co-Grading) URL:** `WS /ws/v1/speech/assess-assignment/{assignment_id}?token=<JWT>` *(tự tạo bản ghi `Submission` ở trạng thái `AI_PROCESSED` kèm `SpeechAssessment.submission_id` và `PhonemeDiagnostic`, trả thêm `"submission_id"` và `"next_due_date": null`)*
- **Audio Format (Mandatory):** Raw PCM 16-bit Signed Little-Endian, **Mono**, **16,000 Hz**, **30ms frames = 960 bytes/frame**.
- **Client $\rightarrow$ Server:**
  1. Continuous **Binary frames** (960 bytes each).
  2. Termination **Text frame**:
     ```json
     {"action": "END_OF_STREAM"}
     ```
- **Server $\rightarrow$ Client:**
  1. Interim streaming update (while speaking):
     ```json
     {"type": "partial", "text": "I think this"}
     ```
  2. Final diagnostic result (`< 1.0s` after `END_OF_STREAM`):
     ```json
     {
       "type": "final",
       "assessment_id": "uuid",
       "transcript": "I think this weather is wonderful",
       "feedback_note": "Phát âm rất tốt!",
       "scores": {
         "accuracy": 86.5,
         "fluency": 82.0,
         "completeness": 100.0,
         "prosody": 80.0,
         "overall": 85.2
       },
       "phonemes": [
         {
           "word": "think",
           "expected": "θ",
           "actual": "s",
           "gop": -2.45,
           "start_ts": 0.12,
           "end_ts": 0.21,
           "color": "RED",
           "is_error": true
         }
       ],
       "next_due_date": "2026-12-20T10:00:00+00:00"
     }
     ```

---

## 5. NLP Grading `ai_feedback` JSONB Schema

- **Listening / Reading (RapidFuzz):**
  ```json
  {
    "method": "rapidfuzz",
    "similarity_percent": 95.83,
    "threshold_percent": 90.0,
    "is_correct": true,
    "best_reference": "pronunciation"
  }
  ```
- **Writing (Sentence-Transformers + LanguageTool + Rubric / AES):**
  ```json
  {
    "method": "minilm_languagetool_rubric",
    "word_count": 98,
    "semantic_similarity": 0.8421,
    "grammar_penalty": 2.5,
    "grammar_issues": [
      {
        "message": "Possible spelling mistake found.",
        "offset": 42,
        "length": 3,
        "replacements": ["the"]
      }
    ]
  }
  ```
