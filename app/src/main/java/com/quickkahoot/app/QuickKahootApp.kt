package com.quickkahoot.app

import android.app.Application
import com.quickkahoot.app.ai.AiAnswerClient
import com.quickkahoot.app.cache.QuestionCache
import com.quickkahoot.app.data.SecureConfigRepository
import com.quickkahoot.app.ocr.OcrProcessor

class QuickKahootApp : Application() {

    lateinit var configRepository: SecureConfigRepository
        private set

    lateinit var questionCache: QuestionCache
        private set

    lateinit var ocrProcessor: OcrProcessor
        private set

    lateinit var aiAnswerClient: AiAnswerClient
        private set

    override fun onCreate() {
        super.onCreate()
        configRepository = SecureConfigRepository(this)
        questionCache = QuestionCache()
        ocrProcessor = OcrProcessor()
        aiAnswerClient = AiAnswerClient()
    }
}
