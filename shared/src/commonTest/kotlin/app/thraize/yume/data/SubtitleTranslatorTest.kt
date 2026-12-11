package app.thraize.yume.data

import kotlin.test.Test
import kotlin.test.assertEquals

class SubtitleTranslatorTest {
    @Test
    fun joinsSentencesOfAResponse() {
        val body = """[[["Hola.\n","Hello.\n",null,null,10],["¿Cómo estás?","How are you?",null,null,10]],null,"en"]"""
        assertEquals("Hola.\n¿Cómo estás?", SubtitleTranslator.parse(body))
    }
}
