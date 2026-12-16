package com.dnc.ailang

import com.dnc.ailang.data.audio.AudioRecorderManager
import com.dnc.ailang.domain.model.PhonemeColor
import com.dnc.ailang.domain.model.ReviewRating
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.model.SubmissionStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class ContractAndAudioSpecTest {

    @Test
    fun audioRecorder_matchesPcm16kHzMono30msContract() {
        assertEquals(16000, AudioRecorderManager.SAMPLE_RATE_HZ)
        assertEquals(960, AudioRecorderManager.CHUNK_BYTES_30MS)
    }

    @Test
    fun domainEnums_matchPostgreSqlAndApiContract() {
        assertEquals(listOf("AGAIN", "HARD", "GOOD", "EASY"), ReviewRating.entries.map { it.name })
        assertEquals(listOf(1, 2, 3, 4), ReviewRating.entries.map { it.value })
        assertEquals(listOf("SPEAKING", "LISTENING", "READING", "WRITING"), SkillType.entries.map { it.name })
        assertEquals(listOf("SUBMITTED", "AI_PROCESSED", "ADMIN_APPROVED"), SubmissionStatus.entries.map { it.name })
        assertEquals(listOf("GREEN", "YELLOW", "RED"), PhonemeColor.entries.map { it.name })
    }
}
