package com.dnc.ailang

import com.dnc.ailang.data.audio.AudioRecorderManager
import com.dnc.ailang.domain.model.PhonemeColor
import com.dnc.ailang.domain.model.ReviewRating
import com.dnc.ailang.domain.model.SkillType
import com.dnc.ailang.domain.model.SubmissionStatus
import com.dnc.ailang.presentation.components.capitalizeEachWord
import com.dnc.ailang.presentation.components.capitalizeWordStartsWhileTyping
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

    @Test
    fun nameFormatting_capitalizesEachWordAndPreservesVietnameseTyping() {
        assertEquals("Phạm Trí Khang", capitalizeEachWord("phạm trí khang"))
        assertEquals("Nguyễn Đức Anh", capitalizeEachWord("  NGUYỄN   đức  ANH "))
        assertEquals("Phạm ", capitalizeWordStartsWhileTyping("phạm "))
        assertEquals("Nguyễn Văn A", capitalizeWordStartsWhileTyping("nguyễn văn a"))
    }
}
