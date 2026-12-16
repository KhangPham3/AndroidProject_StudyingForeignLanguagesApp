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
INSERT INTO users (user_id, email, password_hash, full_name, role, current_level, is_active)
VALUES
    (
        '10000000-0000-0000-0000-000000000001',
        'admin@dnc.edu.vn',
        crypt('Demo@123456', gen_salt('bf', 10)),
        'System Administrator',
        'ADMIN',
        'C2',
        TRUE
    ),
    (
        '10000000-0000-0000-0000-000000000002',
        'lecturer@dnc.edu.vn',
        crypt('Demo@123456', gen_salt('bf', 10)),
        'Dr. Nguyen Minh Chau',
        'LECTURER',
        'C2',
        TRUE
    ),
    (
        '10000000-0000-0000-0000-000000000003',
        'learner1@dnc.edu.vn',
        crypt('Demo@123456', gen_salt('bf', 10)),
        'Tran Gia Khang',
        'LEARNER',
        'A2',
        TRUE
    ),
    (
        '10000000-0000-0000-0000-000000000004',
        'learner2@dnc.edu.vn',
        crypt('Demo@123456', gen_salt('bf', 10)),
        'Le Thi Thanh Truc',
        'LEARNER',
        'B1',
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
