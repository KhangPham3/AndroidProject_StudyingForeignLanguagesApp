-- ============================================================================
-- PROJECT: Hệ thống Học Ngoại ngữ Cá nhân hóa Tích hợp Trí tuệ Nhân tạo
-- SEED DATA: Development & Demo Dataset (Idempotent)
-- Accounts (dev password: Demo@123456): 1 ADMIN, 1 LECTURER, 2 LEARNER
-- Content: 20 General American IPA learning_items + 8 four-skill assignments
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ============================================================================
-- 1. USERS (4 accounts: 1 ADMIN, 1 LECTURER, 2 LEARNER)
-- ============================================================================
INSERT INTO users (
    user_id, username, email, password_hash, full_name,
    birth_date, age, gender, occupation, target_level, learning_goal,
    role, current_level, is_active
)
VALUES
    (
        '10000000-0000-0000-0000-000000000001',
        'admin',
        'admin@dnc.edu.vn',
        crypt('Demo@123456', gen_salt('bf', 10)),
        'System Administrator',
        NULL,
        NULL,
        NULL,
        'OTHER',
        'C2',
        'ACADEMIC',
        'ADMIN',
        'C2',
        TRUE
    ),
    (
        '10000000-0000-0000-0000-000000000002',
        'lecturer',
        'lecturer@dnc.edu.vn',
        crypt('Demo@123456', gen_salt('bf', 10)),
        'Dr. Nguyen Minh Chau',
        NULL,
        NULL,
        NULL,
        'OTHER',
        'C2',
        'ACADEMIC',
        'LECTURER',
        'C2',
        TRUE
    ),
    (
        '10000000-0000-0000-0000-000000000003',
        'learner1',
        'learner1@dnc.edu.vn',
        crypt('Demo@123456', gen_salt('bf', 10)),
        'Tran Gia Khang',
        '2006-05-15',
        20,
        'MALE',
        'STUDENT',
        'B2',
        'IELTS_TOEIC',
        'LEARNER',
        'A2',
        TRUE
    ),
    (
        '10000000-0000-0000-0000-000000000004',
        'learner2',
        'learner2@dnc.edu.vn',
        crypt('Demo@123456', gen_salt('bf', 10)),
        'Le Thi Thanh Truc',
        '2002-08-20',
        24,
        'FEMALE',
        'WORKING_PROFESSIONAL',
        'C1',
        'CAREER',
        'LEARNER',
        'B1',
        TRUE
    ),
    (
        '10000000-0000-0000-0000-000000000005',
        'admin1',
        'admin1@dnc.edu.vn',
        crypt('Admin123', gen_salt('bf', 10)),
        'Quản Trị Viên 1',
        NULL,
        NULL,
        NULL,
        'OTHER',
        'C2',
        'ACADEMIC',
        'ADMIN',
        'C2',
        TRUE
    ),
    (
        '10000000-0000-0000-0000-000000000006',
        'admin2',
        'admin2@dnc.edu.vn',
        crypt('Admin123', gen_salt('bf', 10)),
        'Quản Trị Viên 2',
        NULL,
        NULL,
        NULL,
        'OTHER',
        'C2',
        'ACADEMIC',
        'ADMIN',
        'C2',
        TRUE
    ),
    (
        '10000000-0000-0000-0000-000000000007',
        'lecturer1',
        'lecturer1@dnc.edu.vn',
        crypt('Lecturer123', gen_salt('bf', 10)),
        'ThS. Nguyễn Minh Anh',
        NULL,
        NULL,
        NULL,
        'OTHER',
        'C2',
        'ACADEMIC',
        'LECTURER',
        'C2',
        TRUE
    ),
    (
        '10000000-0000-0000-0000-000000000008',
        'lecturer2',
        'lecturer2@dnc.edu.vn',
        crypt('Lecturer123', gen_salt('bf', 10)),
        'ThS. Trần Hoàng Nam',
        NULL,
        NULL,
        NULL,
        'OTHER',
        'C2',
        'ACADEMIC',
        'LECTURER',
        'C2',
        TRUE
    ),
    (
        '10000000-0000-0000-0000-000000000009',
        'lecturer3',
        'lecturer3@dnc.edu.vn',
        crypt('Lecturer123', gen_salt('bf', 10)),
        'ThS. Lê Thảo Vy',
        NULL,
        NULL,
        NULL,
        'OTHER',
        'C2',
        'ACADEMIC',
        'LECTURER',
        'C2',
        TRUE
    )
ON CONFLICT (email) DO NOTHING;

-- ============================================================================
-- 2. LEARNING ITEMS (20 General American IPA items across A1 - B2)
-- ============================================================================
INSERT INTO learning_items (item_id, content_text, ipa_transcription, sample_audio_url, difficulty_level, topic_tag)
VALUES
    ('20000000-0000-0000-0000-000000000001', 'I think this weather is wonderful.', '/aɪ θɪŋk ðɪs ˈwɛðər ɪz ˈwʌndərfəl/', NULL, 'A2', 'weather'),
    ('20000000-0000-0000-0000-000000000002', 'Could you please repeat that sentence?', '/kʊd ju pliz rɪˈpit ðæt ˈsɛntəns/', NULL, 'A1', 'classroom'),
    ('20000000-0000-0000-0000-000000000003', 'She sells seashells by the seashore.', '/ʃi sɛlz ˈsiˌʃɛlz baɪ ðə ˈsiˌʃɔr/', NULL, 'B1', 'phonetics'),
    ('20000000-0000-0000-0000-000000000004', 'Artificial intelligence personalizes learning.', '/ˌɑrtɪˈfɪʃəl ɪnˈtɛlɪdʒəns ˈpɜrsənəˌlaɪzɪz ˈlɜrnɪŋ/', NULL, 'B2', 'technology'),
    ('20000000-0000-0000-0000-000000000005', 'Thank you very much for your help.', '/θæŋk ju ˈvɛri mʌtʃ fɔr jʊr hɛlp/', NULL, 'A1', 'greetings'),
    ('20000000-0000-0000-0000-000000000006', 'This is my brother and my mother.', '/ðɪs ɪz maɪ ˈbrʌðər ænd maɪ ˈmʌðər/', NULL, 'A1', 'family'),
    ('20000000-0000-0000-0000-000000000007', 'I drink fresh water every morning.', '/aɪ drɪŋk frɛʃ ˈwɔtər ˈɛvri ˈmɔrnɪŋ/', NULL, 'A1', 'daily_routine'),
    ('20000000-0000-0000-0000-000000000008', 'The sheep sleeps on the green ship.', '/ðə ʃip slips ɑn ðə ɡrin ʃɪp/', NULL, 'A2', 'phonetics'),
    ('20000000-0000-0000-0000-000000000009', 'Please check the schedule before class.', '/pliz tʃɛk ðə ˈskɛdʒul bɪˈfɔr klæs/', NULL, 'A2', 'campus'),
    ('20000000-0000-0000-0000-000000000010', 'We usually measure progress every week.', '/wi ˈjuʒuəli ˈmɛʒər ˈprɑɡrɛs ˈɛvri wik/', NULL, 'B1', 'study'),
    ('20000000-0000-0000-0000-000000000011', 'Read the red book on the right desk.', '/rid ðə rɛd bʊk ɑn ðə raɪt dɛsk/', NULL, 'A2', 'phonetics'),
    ('20000000-0000-0000-0000-000000000012', 'Clear pronunciation builds strong confidence.', '/klɪr prəˌnʌnsiˈeɪʃən bɪldz strɔŋ ˈkɑnfɪdəns/', NULL, 'B1', 'speaking'),
    ('20000000-0000-0000-0000-000000000013', 'Spaced repetition strengthens long-term memory.', '/speɪst ˌrɛpɪˈtɪʃən ˈstrɛŋθənz ˈlɔŋˌtɜrm ˈmɛməri/', NULL, 'B2', 'learning_science'),
    ('20000000-0000-0000-0000-000000000014', 'Students practice listening in the language lab.', '/ˈstudənts ˈpræktɪs ˈlɪsənɪŋ ɪn ðə ˈlæŋɡwɪdʒ læb/', NULL, 'A2', 'campus'),
    ('20000000-0000-0000-0000-000000000015', 'Three thousand thoughtful thinkers gathered together.', '/θri ˈθaʊzənd ˈθɔtfəl ˈθɪŋkərz ˈɡæðərd təˈɡɛðər/', NULL, 'B2', 'phonetics'),
    ('20000000-0000-0000-0000-000000000016', 'Can I order a cup of hot coffee?', '/kæn aɪ ˈɔrdər ə kʌp ʌv hɑt ˈkɔfi/', NULL, 'A1', 'food_drink'),
    ('20000000-0000-0000-0000-000000000017', 'The train arrives at seven thirty sharp.', '/ðə treɪn əˈraɪvz æt ˈsɛvən ˈθɜrti ʃɑrp/', NULL, 'A2', 'travel'),
    ('20000000-0000-0000-0000-000000000018', 'Consistent daily habits create remarkable results.', '/kənˈsɪstənt ˈdeɪli ˈhæbɪts kriˈeɪt rɪˈmɑrkəbəl rɪˈzʌlts/', NULL, 'B1', 'motivation'),
    ('20000000-0000-0000-0000-000000000019', 'Software engineers collaborate to solve complex problems.', '/ˈsɔftwɛr ˌɛndʒɪˈnɪrz kəˈlæbəˌreɪt tu sɑlv ˈkɑmplɛks ˈprɑbləmz/', NULL, 'B2', 'technology'),
    ('20000000-0000-0000-0000-000000000020', 'Good feedback helps learners fix small mistakes.', '/ɡʊd ˈfidˌbæk hɛlps ˈlɜrnərz fɪks smɔl mɪˈsteɪks/', NULL, 'B1', 'study')
ON CONFLICT (item_id) DO NOTHING;

-- ============================================================================
-- 3. ASSIGNMENTS (8 four-skill assignments: 2 per skill)
-- ============================================================================
INSERT INTO assignments (assignment_id, created_by, skill_type, title, content_prompt, media_url, reference_answers)
VALUES
    -- SPEAKING (2)
    (
        '30000000-0000-0000-0000-000000000001',
        '10000000-0000-0000-0000-000000000002',
        'SPEAKING',
        'Speaking: Dental Fricatives (/θ/ & /ð/)',
        'Read the following sentence aloud clearly: "I think this weather is wonderful for studying together."',
        NULL,
        '{"expected_text": "I think this weather is wonderful for studying together.", "target_phonemes": ["θ", "ð"]}'::jsonb
    ),
    (
        '30000000-0000-0000-0000-000000000002',
        '10000000-0000-0000-0000-000000000002',
        'SPEAKING',
        'Speaking: Introduce Your Study Goals',
        'Speak for 20-30 seconds introducing yourself and explaining why you want to improve your English pronunciation.',
        NULL,
        '{"topic": "Self introduction and English pronunciation goals", "min_words": 20}'::jsonb
    ),
    -- LISTENING (2)
    (
        '30000000-0000-0000-0000-000000000003',
        '10000000-0000-0000-0000-000000000002',
        'LISTENING',
        'Listening Gap-Fill: Daily Flashcard Routine',
        'Listen to the American English audio and type the exact sentence you hear (6 words).',
        NULL,
        '{"accepted_answers": ["Every morning I review my flashcards", "Every morning I review my flashcards."]}'::jsonb
    ),
    (
        '30000000-0000-0000-0000-000000000004',
        '10000000-0000-0000-0000-000000000002',
        'LISTENING',
        'Listening Dictation: Campus Library Schedule',
        'Listen to the campus announcement and type the complete sentence you hear (7 words).',
        NULL,
        '{"accepted_answers": ["The university library opens at seven thirty", "The university library opens at 7:30"]}'::jsonb
    ),
    -- READING (2)
    (
        '30000000-0000-0000-0000-000000000005',
        '10000000-0000-0000-0000-000000000002',
        'READING',
        'Reading Gap-Fill: Spaced Repetition',
        'Passage: Reviewing vocabulary right before you forget strengthens memory stability. Fill in the key term (two words): "______ ______"',
        NULL,
        '{"accepted_answers": ["spaced repetition"]}'::jsonb
    ),
    (
        '30000000-0000-0000-0000-000000000006',
        '10000000-0000-0000-0000-000000000002',
        'READING',
        'Reading Vocabulary: Accurate Pronunciation',
        'Passage: Phoneme-level diagnostics help learners correct individual speech sounds. Type the single word meaning "the way in which a word is spoken".',
        NULL,
        '{"accepted_answers": ["pronunciation"]}'::jsonb
    ),
    -- WRITING (2)
    (
        '30000000-0000-0000-0000-000000000007',
        '10000000-0000-0000-0000-000000000002',
        'WRITING',
        'Essay: Benefits of Spaced Repetition',
        'Write 80-150 words explaining how spaced repetition helps students remember English vocabulary for a long time.',
        NULL,
        '{"topic": "Spaced repetition improves long-term vocabulary retention by scheduling reviews before forgetting.", "sample_essay": "Spaced repetition is one of the most effective strategies for learning English vocabulary. Instead of cramming many words in a single night, learners review each card at increasing intervals based on how well they remember it. When a word feels difficult, the algorithm schedules it sooner to reinforce memory. Over time, stability grows and students can recall vocabulary naturally during speaking and writing.", "min_words": 60, "max_words": 200}'::jsonb
    ),
    (
        '30000000-0000-0000-0000-000000000008',
        '10000000-0000-0000-0000-000000000002',
        'WRITING',
        'Paragraph: AI Feedback in Pronunciation Practice',
        'Write 80-150 words describing how real-time AI pronunciation feedback combined with lecturer co-grading helps English learners improve faster.',
        NULL,
        '{"topic": "Real-time AI pronunciation diagnostics and lecturer feedback help learners identify phoneme errors and build speaking confidence.", "sample_essay": "Combining artificial intelligence with lecturer guidance creates a balanced environment for English learners. Real-time speech analysis immediately highlights mispronounced phonemes so students can correct their articulation during daily practice. Meanwhile, lecturers review complex essays and speaking assignments to provide nuanced advice and confirm final scores. Together, instant feedback and human expertise accelerate language mastery.", "min_words": 60, "max_words": 200}'::jsonb
    )
ON CONFLICT (assignment_id) DO NOTHING;

-- ============================================================================
-- 4. CO-GRADING DEMO SUBMISSIONS, SPEECH ASSESSMENTS & PHONEME DIAGNOSTICS
-- ============================================================================
INSERT INTO submissions (
    submission_id, user_id, assignment_id, student_answer,
    ai_score, ai_feedback, lecturer_score, lecturer_feedback,
    reviewed_by, final_score, status, inter_rater_agreement,
    submitted_at, approved_at
)
VALUES
    -- 10 ADMIN_APPROVED across 4 skills (for Analytics & Co-Grading History)
    (
        '40000000-0000-0000-0000-000000000001',
        '10000000-0000-0000-0000-000000000003',
        '30000000-0000-0000-0000-000000000001',
        'I think this weather is wonderful for studying together.',
        84.5,
        '{"method": "speech_gop", "scores": {"accuracy": 86.0, "fluency": 85.0, "completeness": 100.0, "prosody": 82.0, "overall": 84.5}}'::jsonb,
        86.0,
        'Phát âm /θ/ và /ð/ rõ ràng, ngữ điệu tự nhiên.',
        '10000000-0000-0000-0000-000000000002',
        86.0,
        'ADMIN_APPROVED',
        1.5,
        NOW() - INTERVAL '6 days',
        NOW() - INTERVAL '5 days'
    ),
    (
        '40000000-0000-0000-0000-000000000002',
        '10000000-0000-0000-0000-000000000004',
        '30000000-0000-0000-0000-000000000001',
        'I think this weather is wonderful for studying together.',
        72.0,
        '{"method": "speech_gop", "scores": {"accuracy": 70.5, "fluency": 75.0, "completeness": 100.0, "prosody": 74.0, "overall": 72.0}}'::jsonb,
        75.0,
        'Cần luyện thêm âm /θ/ trong từ think để tránh nhầm sang /s/.',
        '10000000-0000-0000-0000-000000000002',
        75.0,
        'ADMIN_APPROVED',
        3.0,
        NOW() - INTERVAL '5 days',
        NOW() - INTERVAL '4 days'
    ),
    (
        '40000000-0000-0000-0000-000000000003',
        '10000000-0000-0000-0000-000000000003',
        '30000000-0000-0000-0000-000000000002',
        'Hello teacher, my name is Khang and I practice American English daily to improve my speaking fluency.',
        64.0,
        '{"method": "speech_gop", "scores": {"accuracy": 68.0, "fluency": 65.0, "completeness": 90.0, "prosody": 66.0, "overall": 64.0}}'::jsonb,
        81.0,
        'Nội dung giới thiệu tốt dù micro phòng hơi ồn nên AI chấm thấp hơn thực tế.',
        '10000000-0000-0000-0000-000000000002',
        81.0,
        'ADMIN_APPROVED',
        17.0,
        NOW() - INTERVAL '5 days',
        NOW() - INTERVAL '4 days'
    ),
    (
        '40000000-0000-0000-0000-000000000004',
        '10000000-0000-0000-0000-000000000003',
        '30000000-0000-0000-0000-000000000003',
        'Every morning I review my flashcards.',
        100.0,
        '{"method": "rapidfuzz", "similarity_percent": 100.0, "threshold_percent": 90.0, "is_correct": true}'::jsonb,
        100.0,
        'Nghe chính xác 100% câu mẫu.',
        '10000000-0000-0000-0000-000000000002',
        100.0,
        'ADMIN_APPROVED',
        0.0,
        NOW() - INTERVAL '4 days',
        NOW() - INTERVAL '3 days'
    ),
    (
        '40000000-0000-0000-0000-000000000005',
        '10000000-0000-0000-0000-000000000004',
        '30000000-0000-0000-0000-000000000004',
        'The university library opens at seven thirtie',
        92.5,
        '{"method": "rapidfuzz", "similarity_percent": 92.5, "threshold_percent": 90.0, "is_correct": true}'::jsonb,
        90.0,
        'Nghe đúng ý nhưng lưu ý chính tả từ thirty.',
        '10000000-0000-0000-0000-000000000002',
        90.0,
        'ADMIN_APPROVED',
        2.5,
        NOW() - INTERVAL '4 days',
        NOW() - INTERVAL '3 days'
    ),
    (
        '40000000-0000-0000-0000-000000000006',
        '10000000-0000-0000-0000-000000000003',
        '30000000-0000-0000-0000-000000000005',
        'spaced repetition',
        100.0,
        '{"method": "rapidfuzz", "similarity_percent": 100.0, "threshold_percent": 90.0, "is_correct": true}'::jsonb,
        100.0,
        'Chính xác tuyệt đối.',
        '10000000-0000-0000-0000-000000000002',
        100.0,
        'ADMIN_APPROVED',
        0.0,
        NOW() - INTERVAL '3 days',
        NOW() - INTERVAL '2 days'
    ),
    (
        '40000000-0000-0000-0000-000000000007',
        '10000000-0000-0000-0000-000000000004',
        '30000000-0000-0000-0000-000000000006',
        'pronounciation',
        81.0,
        '{"method": "rapidfuzz", "similarity_percent": 81.48, "threshold_percent": 90.0, "is_correct": false}'::jsonb,
        85.0,
        'Chú ý chính tả chuẩn: pronunciation (không có chữ o sau n).',
        '10000000-0000-0000-0000-000000000002',
        85.0,
        'ADMIN_APPROVED',
        4.0,
        NOW() - INTERVAL '3 days',
        NOW() - INTERVAL '2 days'
    ),
    (
        '40000000-0000-0000-0000-000000000008',
        '10000000-0000-0000-0000-000000000003',
        '30000000-0000-0000-0000-000000000007',
        'Spaced repetition helps learners retain English vocabulary over a long period by scheduling card reviews right before forgetting occurs. Instead of memorizing fifty words in one night, students revisit difficult items sooner and stable words later, building lasting recall.',
        88.4,
        '{"method": "nlp_rubric", "semantic_similarity": 0.89, "word_count": 38, "grammar_issues": []}'::jsonb,
        86.0,
        'Bố cục mạch lạc, dùng từ chính xác và bám sát chủ đề FSRS.',
        '10000000-0000-0000-0000-000000000002',
        86.0,
        'ADMIN_APPROVED',
        2.4,
        NOW() - INTERVAL '2 days',
        NOW() - INTERVAL '1 day'
    ),
    (
        '40000000-0000-0000-0000-000000000009',
        '10000000-0000-0000-0000-000000000004',
        '30000000-0000-0000-0000-000000000007',
        'Spaced repetition is very useful for remembering vocabulary. When I use flashcards every morning, hard words return quickly while easy words wait many days.',
        79.0,
        '{"method": "nlp_rubric", "semantic_similarity": 0.78, "word_count": 25, "grammar_issues": []}'::jsonb,
        74.0,
        'Ý đúng nhưng đoạn văn còn hơi ngắn so với yêu cầu 80-150 từ.',
        '10000000-0000-0000-0000-000000000002',
        74.0,
        'ADMIN_APPROVED',
        5.0,
        NOW() - INTERVAL '2 days',
        NOW() - INTERVAL '1 day'
    ),
    (
        '40000000-0000-0000-0000-000000000010',
        '10000000-0000-0000-0000-000000000003',
        '30000000-0000-0000-0000-000000000008',
        'Combining AI pronunciation diagnostics with lecturer guidance helps students detect phoneme errors immediately and build speaking confidence every day.',
        72.5,
        '{"method": "nlp_rubric", "semantic_similarity": 0.85, "word_count": 20, "grammar_issues": []}'::jsonb,
        78.0,
        'Từ vựng học thuật tốt, nên mở rộng thêm ví dụ thực tế.',
        '10000000-0000-0000-0000-000000000002',
        78.0,
        'ADMIN_APPROVED',
        5.5,
        NOW() - INTERVAL '2 days',
        NOW() - INTERVAL '1 day'
    ),
    -- 3 AI_PROCESSED pending submissions ready for live Streamlit Co-Grading demo
    (
        '40000000-0000-0000-0000-000000000011',
        '10000000-0000-0000-0000-000000000003',
        '30000000-0000-0000-0000-000000000001',
        'I think this weather is wonderful for studying together.',
        76.4,
        '{"method": "speech_gop", "scores": {"accuracy": 74.5, "fluency": 82.0, "completeness": 100.0, "prosody": 78.0, "overall": 76.4}, "phonemes": [{"word": "I", "expected": "aɪ", "actual": "aɪ", "gop": -0.25, "start_ts": 0.08, "end_ts": 0.22, "color": "GREEN", "is_error": false}, {"word": "think", "expected": "θ", "actual": "s", "gop": -2.42, "start_ts": 0.24, "end_ts": 0.36, "color": "RED", "is_error": true}, {"word": "think", "expected": "ɪ", "actual": "ɪ", "gop": -0.41, "start_ts": 0.36, "end_ts": 0.46, "color": "GREEN", "is_error": false}, {"word": "think", "expected": "ŋ", "actual": "n", "gop": -1.35, "start_ts": 0.46, "end_ts": 0.56, "color": "YELLOW", "is_error": false}, {"word": "think", "expected": "k", "actual": "k", "gop": -0.18, "start_ts": 0.56, "end_ts": 0.66, "color": "GREEN", "is_error": false}, {"word": "this", "expected": "ð", "actual": "z", "gop": -2.15, "start_ts": 0.70, "end_ts": 0.82, "color": "RED", "is_error": true}, {"word": "weather", "expected": "w", "actual": "w", "gop": -0.30, "start_ts": 0.96, "end_ts": 1.08, "color": "GREEN", "is_error": false}, {"word": "weather", "expected": "ɛ", "actual": "ɛ", "gop": -1.12, "start_ts": 1.08, "end_ts": 1.22, "color": "YELLOW", "is_error": false}]}'::jsonb,
        NULL,
        NULL,
        NULL,
        NULL,
        'AI_PROCESSED',
        NULL,
        NOW() - INTERVAL '3 hours',
        NULL
    ),
    (
        '40000000-0000-0000-0000-000000000012',
        '10000000-0000-0000-0000-000000000004',
        '30000000-0000-0000-0000-000000000007',
        'Spaced repetition help students remember teh English vocabulary for a long time. Reviewing flashcards before forgetting makes memory stronger and reduces stress before exams.',
        77.2,
        '{"method": "nlp_rubric", "semantic_similarity": 0.84, "word_count": 25, "grammar_issues": [{"message": "Subject-verb agreement: singular noun takes helps.", "offset": 18, "length": 4, "replacements": ["helps"]}, {"message": "Possible spelling mistake found.", "offset": 41, "length": 3, "replacements": ["the"]}]}'::jsonb,
        NULL,
        NULL,
        NULL,
        NULL,
        'AI_PROCESSED',
        NULL,
        NOW() - INTERVAL '2 hours',
        NULL
    ),
    (
        '40000000-0000-0000-0000-000000000013',
        '10000000-0000-0000-0000-000000000004',
        '30000000-0000-0000-0000-000000000003',
        'Every morning I review my flashcard',
        96.5,
        '{"method": "rapidfuzz", "similarity_percent": 98.59, "threshold_percent": 90.0, "is_correct": true, "best_reference": "Every morning I review my flashcards"}'::jsonb,
        NULL,
        NULL,
        NULL,
        NULL,
        'AI_PROCESSED',
        NULL,
        NOW() - INTERVAL '1 hour',
        NULL
    )
ON CONFLICT (submission_id) DO NOTHING;

INSERT INTO speech_assessments (
    assessment_id, submission_id, user_id, item_id,
    accuracy_score, fluency_score, completeness_score, prosody_score, overall_score, created_at
)
VALUES
    (
        '50000000-0000-0000-0000-000000000011',
        '40000000-0000-0000-0000-000000000011',
        '10000000-0000-0000-0000-000000000003',
        '20000000-0000-0000-0000-000000000001',
        74.5, 82.0, 100.0, 78.0, 76.4,
        NOW() - INTERVAL '3 hours'
    )
ON CONFLICT (assessment_id) DO NOTHING;

INSERT INTO phoneme_diagnostics (
    diagnostic_id, assessment_id, word_text, expected_phoneme, actual_phoneme,
    gop_score, start_ts, end_ts, is_error
)
VALUES
    ('60000000-0000-0000-0000-000000000001', '50000000-0000-0000-0000-000000000011', 'I', 'aɪ', 'aɪ', -0.25, 0.08, 0.22, FALSE),
    ('60000000-0000-0000-0000-000000000002', '50000000-0000-0000-0000-000000000011', 'think', 'θ', 's', -2.42, 0.24, 0.36, TRUE),
    ('60000000-0000-0000-0000-000000000003', '50000000-0000-0000-0000-000000000011', 'think', 'ɪ', 'ɪ', -0.41, 0.36, 0.46, FALSE),
    ('60000000-0000-0000-0000-000000000004', '50000000-0000-0000-0000-000000000011', 'think', 'ŋ', 'n', -1.35, 0.46, 0.56, FALSE),
    ('60000000-0000-0000-0000-000000000005', '50000000-0000-0000-0000-000000000011', 'think', 'k', 'k', -0.18, 0.56, 0.66, FALSE),
    ('60000000-0000-0000-0000-000000000006', '50000000-0000-0000-0000-000000000011', 'this', 'ð', 'z', -2.15, 0.70, 0.82, TRUE),
    ('60000000-0000-0000-0000-000000000007', '50000000-0000-0000-0000-000000000011', 'weather', 'w', 'w', -0.30, 0.96, 1.08, FALSE),
    ('60000000-0000-0000-0000-000000000008', '50000000-0000-0000-0000-000000000011', 'weather', 'ɛ', 'ɛ', -1.12, 1.08, 1.22, FALSE)
ON CONFLICT (diagnostic_id) DO NOTHING;

-- ============================================================================
-- 5. C1-C2 (HARD) LEARNING ITEMS & 3-TIER ASSIGNMENT DIFFICULTY LEVELS
-- ============================================================================
INSERT INTO learning_items (item_id, content_text, ipa_transcription, sample_audio_url, difficulty_level, topic_tag)
VALUES
    ('20000000-0000-0000-0000-000000000021', 'Simultaneous interpretability enhances algorithmic transparency.', '/ˌsaɪməlˈteɪniəs ɪnˌtɜrprɪtəˈbɪləti ɛnˈhænsɪz ˌælɡəˈrɪðmɪk trænsˈpɛrənsi/', NULL, 'C1', 'research'),
    ('20000000-0000-0000-0000-000000000022', 'Comprehensive diagnostic feedback accelerates phonological acquisition.', '/ˌkɑmprəˈhɛnsɪv ˌdaɪəɡˈnɑstɪk ˈfidˌbæk ækˈsɛləˌreɪts ˌfoʊnəˈlɑdʒɪkəl ˌækwəˈzɪʃən/', NULL, 'C1', 'linguistics'),
    ('20000000-0000-0000-0000-000000000023', 'Quantitative evaluation substantiates cross-linguistic generalization.', '/ˈkwɑntəˌteɪtɪv ɪˌvæljuˈeɪʃən səbˈstænʃiˌeɪts krɔs lɪŋˈɡwɪstɪk ˌdʒɛnrələˈzeɪʃən/', NULL, 'C2', 'academia'),
    ('20000000-0000-0000-0000-000000000024', 'Sustainable technological innovation requires interdisciplinary collaboration.', '/səˈsteɪnəbəl ˌtɛknəˈlɑdʒɪkəl ˌɪnəˈveɪʃən rɪˈkwaɪrz ˌɪntərdɪˈsɪpləˌnɛri kəˌlæbəˈreɪʃən/', NULL, 'C1', 'innovation'),
    ('20000000-0000-0000-0000-000000000025', 'Empirical evidence demonstrates substantial cognitive neuroplasticity.', '/ɛmˈpɪrɪkəl ˈɛvɪdəns ˈdɛmənˌstreɪts səbˈstænʃəl ˈkɑɡnɪtɪv ˌnʊroʊplæˈstɪsəti/', NULL, 'C2', 'neuroscience'),
    ('20000000-0000-0000-0000-000000000026', 'Rigorous empirical methodology mitigates statistical discrepancy.', '/ˈrɪɡərəs ɛmˈpɪrɪkəl ˌmɛθəˈdɑlədʒi ˈmɪtɪˌɡeɪts stəˈtɪstɪkəl dɪˈskrɛpənsi/', NULL, 'C2', 'methodology')
ON CONFLICT (item_id) DO NOTHING;

-- Attach CEFR difficulty_level to existing 8 assignments (Easy=A1-A2, Normal=B1-B2)
UPDATE assignments
SET reference_answers = reference_answers || '{"difficulty_level": "A2"}'::jsonb
WHERE assignment_id IN (
    '30000000-0000-0000-0000-000000000001',
    '30000000-0000-0000-0000-000000000003',
    '30000000-0000-0000-0000-000000000005'
) AND NOT (reference_answers ? 'difficulty_level');

UPDATE assignments
SET reference_answers = reference_answers || '{"difficulty_level": "A1"}'::jsonb
WHERE assignment_id = '30000000-0000-0000-0000-000000000006'
  AND NOT (reference_answers ? 'difficulty_level');

UPDATE assignments
SET reference_answers = reference_answers || '{"difficulty_level": "B1"}'::jsonb
WHERE assignment_id IN (
    '30000000-0000-0000-0000-000000000002',
    '30000000-0000-0000-0000-000000000004',
    '30000000-0000-0000-0000-000000000007'
) AND NOT (reference_answers ? 'difficulty_level');

UPDATE assignments
SET reference_answers = reference_answers || '{"difficulty_level": "B2"}'::jsonb
WHERE assignment_id = '30000000-0000-0000-0000-000000000008'
  AND NOT (reference_answers ? 'difficulty_level');

-- Add 4 Hard (C1-C2) assignments across all 4 skills
INSERT INTO assignments (assignment_id, created_by, skill_type, title, content_prompt, media_url, reference_answers)
VALUES
    (
        '30000000-0000-0000-0000-000000000009',
        '10000000-0000-0000-0000-000000000002',
        'SPEAKING',
        'Speaking (Hard): Academic Phonology & Rhythm',
        'Read the academic sentence aloud with clear stress and rhythm: "Comprehensive diagnostic feedback accelerates phonological acquisition."',
        NULL,
        '{"expected_text": "Comprehensive diagnostic feedback accelerates phonological acquisition.", "target_phonemes": ["k", "æ", "f", "θ", "ʃ"], "difficulty_level": "C1"}'::jsonb
    ),
    (
        '30000000-0000-0000-0000-000000000010',
        '10000000-0000-0000-0000-000000000002',
        'LISTENING',
        'Listening (Hard): Interdisciplinary Research',
        'Listen carefully to the academic statement and transcribe the exact sentence you hear (7 words).',
        NULL,
        '{"accepted_answers": ["Sustainable technological innovation requires interdisciplinary collaboration", "Sustainable technological innovation requires interdisciplinary collaboration."], "difficulty_level": "C1"}'::jsonb
    ),
    (
        '30000000-0000-0000-0000-000000000011',
        '10000000-0000-0000-0000-000000000002',
        'READING',
        'Reading (Hard): Cognitive Neuroplasticity',
        'Passage: Repeated active recall induces lasting synaptic remodeling across bilingual neural pathways, proving substantial cognitive ______. Fill in the exact scientific noun (1 word).',
        NULL,
        '{"accepted_answers": ["neuroplasticity"], "difficulty_level": "C1"}'::jsonb
    ),
    (
        '30000000-0000-0000-0000-000000000012',
        '10000000-0000-0000-0000-000000000002',
        'WRITING',
        'Essay (Hard): Empirical Evaluation in AI Education',
        'Write 100-180 words critically evaluating how human-in-the-loop co-grading mitigates algorithmic bias and guarantees academic integrity in automated language assessment.',
        NULL,
        '{"topic": "Human-in-the-loop co-grading balances automated scalability with human pedagogical judgment to mitigate algorithmic bias and ensure fair language assessment.", "sample_essay": "While automated speech and essay scoring models deliver immediate feedback at scale, purely algorithmic assessment remains vulnerable to contextual blind spots and domain shifts. Integrating human-in-the-loop co-grading resolves this limitation by separating instant provisional AI scores from validated final grades approved by experienced lecturers. Furthermore, continuously monitoring inter-rater agreement metrics such as mean absolute error enables institutions to detect calibration drift early and preserve rigorous academic standards.", "min_words": 80, "max_words": 200, "difficulty_level": "C2"}'::jsonb
    )
ON CONFLICT (assignment_id) DO NOTHING;
