package com.quickkahoot.app.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class AiAnswerClientTest {

    @Test
    fun parseGeminiResponse_extractsText() {
        val json = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      { "text": "Paris" }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        assertEquals("Paris", AiAnswerClient.parseGeminiResponse(json))
    }

    @Test
    fun parseOpenAiResponse_extractsText() {
        val json = """
            {
              "choices": [
                {
                  "message": {
                    "content": "Photosynthesis"
                  }
                }
              ]
            }
        """.trimIndent()
        assertEquals("Photosynthesis", AiAnswerClient.parseOpenAiResponse(json))
    }

    @Test
    fun cleanAnswer_stripsPrefixesAndQuotes() {
        assertEquals("Jupiter", AiAnswerClient.cleanAnswer("Answer: \"Jupiter\""))
        assertEquals("42", AiAnswerClient.cleanAnswer("  '42'  "))
    }
}
