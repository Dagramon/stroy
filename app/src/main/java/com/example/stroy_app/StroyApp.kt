package com.example.stroy_app

import android.app.Application
import com.example.stroy_app.data.db.AppDatabase
import com.example.stroy_app.data.repository.StroyRepository

class StroyApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.get(this) }
    val repository: StroyRepository by lazy { StroyRepository(database) }

    override fun onCreate() {
        super.onCreate()
        // Гарантируем создание и заполнение локальной БД при старте приложения,
        // не дожидаясь, пока какой-либо экран начнёт читать данные.
        database.start()
    }
}
