package com.example.stroy_app.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * Локальная SQLite-БД, структура которой повторяет таблицы из строй.sql (karamov_stroy).
 * Имена таблиц/колонок сохранены как в MS SQL скрипте (типизированы под SQLite).
 *
 * ВАЖНО: в этой БД имена колонок содержат пробелы (например, "Процент отчисления").
 * SQLiteDatabase.insert()/update() подставляют ключи ContentValues в SQL как есть,
 * поэтому все ключи оборачиваются в квадратные скобки — см. [cv].
 */
class AppDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    private val observers = MutableStateFlow(0L)
    private val appContext: Context = context.applicationContext

    private fun notifyChanged() { observers.value = observers.value + 1 }

    fun <T> observe(query: () -> T): Flow<T> = observers.map { query() }

    /** ContentValues с экранированными именами колонок. */
    private fun cv(vararg pairs: Pair<String, Any?>): ContentValues = ContentValues().apply {
        pairs.forEach { (name, value) ->
            val key = "[$name]"
            when (value) {
                null -> putNull(key)
                is Int -> put(key, value)
                is Long -> put(key, value)
                is Double -> put(key, value)
                is Float -> put(key, value)
                is Boolean -> put(key, value)
                is String -> put(key, value)
                else -> put(key, value.toString())
            }
        }
    }

    /**
     * Открывает БД при старте приложения и гарантирует, что демо-данные на месте.
     * Если файл БД повреждён или создан несовместимой версией — он удаляется
     * и создаётся заново, после чего БД заполняется демо-данными.
     */
    fun start() {
        try {
            ensureSeeded()
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Не удалось открыть БД, пересоздаём файл", e)
            try {
                close()
                appContext.deleteDatabase(DB_NAME)
                ensureSeeded()
            } catch (e2: Exception) {
                android.util.Log.e(TAG, "Повторная инициализация БД не удалась", e2)
            }
        }
    }

    private fun ensureSeeded() {
        val db = writableDatabase
        if (tableCount(db, "Клиенты") == 0) {
            android.util.Log.i(TAG, "БД пустая — заполняем демо-данными")
            db.beginTransaction()
            try {
                seed(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        android.util.Log.i(
            TAG,
            "БД готова: бригадиры=" + tableCount(db, "Бригадиры") +
                ", клиенты=" + tableCount(db, "Клиенты") +
                ", услуги=" + tableCount(db, "Услуги") +
                ", материалы=" + tableCount(db, "Материалы") +
                ", заказы=" + tableCount(db, "Заказы")
        )
        notifyChanged()
    }

    private fun tableCount(db: SQLiteDatabase, table: String): Int =
        db.rawQuery("SELECT COUNT(*) FROM [$table]", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE [Бригадиры](
                [Номер бригадира] INTEGER NOT NULL PRIMARY KEY,
                [ФИО] TEXT NOT NULL,
                [Должность] TEXT NOT NULL,
                [Процент отчисления] INTEGER NOT NULL,
                [Телефон] TEXT NOT NULL
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE [Клиенты](
                [Номер клиента] INTEGER NOT NULL PRIMARY KEY,
                [ФИО] TEXT NOT NULL,
                [Телефон] TEXT NOT NULL,
                [Почта] TEXT NOT NULL,
                [Адрес] TEXT NOT NULL
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE [Категории услуг](
                [Номер категории] INTEGER NOT NULL PRIMARY KEY,
                [Название] TEXT NOT NULL
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE [Услуги](
                [Номер услуги] INTEGER NOT NULL PRIMARY KEY,
                [Номер категории] INTEGER NOT NULL,
                [Название] TEXT NOT NULL,
                [Ед. изм.] TEXT NOT NULL,
                [Цена] REAL NOT NULL,
                FOREIGN KEY([Номер категории]) REFERENCES [Категории услуг]([Номер категории])
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE [Материалы](
                [Номер материала] INTEGER NOT NULL PRIMARY KEY,
                [Название] TEXT NOT NULL,
                [Ед. изм.] TEXT NOT NULL,
                [Цена] REAL NOT NULL,
                [Остаток] INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE [Заказы](
                [Номер заказа] INTEGER NOT NULL PRIMARY KEY,
                [Номер клиента] INTEGER NOT NULL,
                [Номер бригадира] INTEGER NOT NULL,
                [Адрес] TEXT NOT NULL,
                [Дата создания] TEXT NOT NULL,
                [Начало работ] TEXT NOT NULL,
                [Конец работ] TEXT NOT NULL,
                [Непредвиденные расходы] REAL NOT NULL,
                [Статус] TEXT NOT NULL,
                [Сумма] REAL NOT NULL,
                FOREIGN KEY([Номер клиента]) REFERENCES [Клиенты]([Номер клиента]),
                FOREIGN KEY([Номер бригадира]) REFERENCES [Бригадиры]([Номер бригадира])
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE [Позиции заказа](
                [Номер позиции] INTEGER NOT NULL PRIMARY KEY,
                [Номер заказа] INTEGER NOT NULL,
                [Номер услуги] INTEGER NOT NULL,
                [Количество] INTEGER NOT NULL,
                [Цена] REAL NOT NULL,
                FOREIGN KEY([Номер заказа]) REFERENCES [Заказы]([Номер заказа]) ON DELETE CASCADE,
                FOREIGN KEY([Номер услуги]) REFERENCES [Услуги]([Номер услуги])
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE [Расход материалов](
                [Номер расхода] INTEGER NOT NULL PRIMARY KEY,
                [Номер заказа] INTEGER NOT NULL,
                [Номер материала] INTEGER NOT NULL,
                [Количество] INTEGER NOT NULL,
                [Цена] REAL NOT NULL,
                FOREIGN KEY([Номер заказа]) REFERENCES [Заказы]([Номер заказа]) ON DELETE CASCADE,
                FOREIGN KEY([Номер материала]) REFERENCES [Материалы]([Номер материала])
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE [Документы](
                [Номер документа] INTEGER NOT NULL PRIMARY KEY,
                [Номер заказа] INTEGER NOT NULL,
                [Тип документа] TEXT NOT NULL,
                [Дата формирования] TEXT NOT NULL,
                [Путь к файлу] TEXT NOT NULL,
                FOREIGN KEY([Номер заказа]) REFERENCES [Заказы]([Номер заказа]) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE [Образцы ремонта](
                [Номер образца] INTEGER NOT NULL PRIMARY KEY,
                [Номер услуги] INTEGER NOT NULL,
                [Путь к файлу] TEXT NOT NULL,
                [Описание] TEXT,
                FOREIGN KEY([Номер услуги]) REFERENCES [Услуги]([Номер услуги]) ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE [Фотографии](
                [Номер фото] INTEGER NOT NULL PRIMARY KEY,
                [Номер заказа] INTEGER NOT NULL,
                [Номер услуги] INTEGER NOT NULL,
                [Путь к файлу] TEXT NOT NULL,
                FOREIGN KEY([Номер заказа]) REFERENCES [Заказы]([Номер заказа]) ON DELETE CASCADE,
                FOREIGN KEY([Номер услуги]) REFERENCES [Услуги]([Номер услуги])
            )
        """.trimIndent())
        seed(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS [Фотографии]")
        db.execSQL("DROP TABLE IF EXISTS [Образцы ремонта]")
        db.execSQL("DROP TABLE IF EXISTS [Документы]")
        db.execSQL("DROP TABLE IF EXISTS [Расход материалов]")
        db.execSQL("DROP TABLE IF EXISTS [Позиции заказа]")
        db.execSQL("DROP TABLE IF EXISTS [Заказы]")
        db.execSQL("DROP TABLE IF EXISTS [Материалы]")
        db.execSQL("DROP TABLE IF EXISTS [Услуги]")
        db.execSQL("DROP TABLE IF EXISTS [Категории услуг]")
        db.execSQL("DROP TABLE IF EXISTS [Клиенты]")
        db.execSQL("DROP TABLE IF EXISTS [Бригадиры]")
        onCreate(db)
    }

    private fun seed(db: SQLiteDatabase) {
        fun ins(table: String, values: ContentValues) = db.insertOrThrow("[$table]", null, values)

        // Бригадиры (5)
        ins("Бригадиры", cv("Номер бригадира" to 1, "ФИО" to "Иванов Сергей Петрович", "Должность" to "Прораб", "Процент отчисления" to 10, "Телефон" to "+7 (900) 111-22-33"))
        ins("Бригадиры", cv("Номер бригадира" to 2, "ФИО" to "Петров Алексей Игоревич", "Должность" to "Старший мастер", "Процент отчисления" to 8, "Телефон" to "+7 (900) 444-55-66"))
        ins("Бригадиры", cv("Номер бригадира" to 3, "ФИО" to "Сидорова Мария Олеговна", "Должность" to "Бригадир отделочников", "Процент отчисления" to 12, "Телефон" to "+7 (900) 777-88-99"))
        ins("Бригадиры", cv("Номер бригадира" to 4, "ФИО" to "Гафуров Ринат Фаридович", "Должность" to "Бригадир сантехников", "Процент отчисления" to 9, "Телефон" to "+7 (917) 222-33-44"))
        ins("Бригадиры", cv("Номер бригадира" to 5, "ФИО" to "Егоров Дмитрий Николаевич", "Должность" to "Бригадир электриков", "Процент отчисления" to 11, "Телефон" to "+7 (927) 555-66-77"))

        // Клиенты (6)
        ins("Клиенты", cv("Номер клиента" to 1, "ФИО" to "Кузнецов Дмитрий Андреевич", "Телефон" to "+7 (911) 000-11-22", "Почта" to "kuznetsov@mail.ru", "Адрес" to "г. Казань, ул. Ленина, 10-45"))
        ins("Клиенты", cv("Номер клиента" to 2, "ФИО" to "Ахметова Лейсан Рустемовна", "Телефон" to "+7 (911) 000-33-44", "Почта" to "ahmetova@gmail.com", "Адрес" to "г. Казань, пр. Победы, 25-12"))
        ins("Клиенты", cv("Номер клиента" to 3, "ФИО" to "Галимов Руслан Ильдарович", "Телефон" to "+7 (911) 000-55-66", "Почта" to "galimov@yandex.ru", "Адрес" to "г. Казань, ул. Чистопольская, 5-78"))
        ins("Клиенты", cv("Номер клиента" to 4, "ФИО" to "Смирнова Елена Викторовна", "Телефон" to "+7 (987) 123-45-67", "Почта" to "smirnova.ev@mail.ru", "Адрес" to "г. Казань, ул. Декабристов, 183-9"))
        ins("Клиенты", cv("Номер клиента" to 5, "ФИО" to "Хакимов Булат Рамилевич", "Телефон" to "+7 (937) 654-32-10", "Почта" to "khakimov.b@yandex.ru", "Адрес" to "г. Казань, ул. Адоратского, 12-34"))
        ins("Клиенты", cv("Номер клиента" to 6, "ФИО" to "Новиков Артём Сергеевич", "Телефон" to "+7 (951) 222-18-90", "Почта" to "novikov.artem@gmail.com", "Адрес" to "г. Казань, ул. Кремлёвская, 2-15"))

        // Категории услуг (5)
        ins("Категории услуг", cv("Номер категории" to 1, "Название" to "Черновые работы"))
        ins("Категории услуг", cv("Номер категории" to 2, "Название" to "Отделочные работы"))
        ins("Категории услуг", cv("Номер категории" to 3, "Название" to "Сантехника"))
        ins("Категории услуг", cv("Номер категории" to 4, "Название" to "Электрика"))
        ins("Категории услуг", cv("Номер категории" to 5, "Название" to "Напольные покрытия"))

        // Услуги (10)
        ins("Услуги", cv("Номер услуги" to 1, "Номер категории" to 1, "Название" to "Демонтаж старых покрытий", "Ед. изм." to "м2", "Цена" to 350.0))
        ins("Услуги", cv("Номер услуги" to 2, "Номер категории" to 1, "Название" to "Выравнивание стен (штукатурка)", "Ед. изм." to "м2", "Цена" to 650.0))
        ins("Услуги", cv("Номер услуги" to 3, "Номер категории" to 2, "Название" to "Поклейка обоев", "Ед. изм." to "м2", "Цена" to 450.0))
        ins("Услуги", cv("Номер услуги" to 4, "Номер категории" to 5, "Название" to "Укладка ламината", "Ед. изм." to "м2", "Цена" to 700.0))
        ins("Услуги", cv("Номер услуги" to 5, "Номер категории" to 2, "Название" to "Покраска потолка", "Ед. изм." to "м2", "Цена" to 400.0))
        ins("Услуги", cv("Номер услуги" to 6, "Номер категории" to 3, "Название" to "Установка смесителя", "Ед. изм." to "шт", "Цена" to 1500.0))
        ins("Услуги", cv("Номер услуги" to 7, "Номер категории" to 3, "Название" to "Установка унитаза", "Ед. изм." to "шт", "Цена" to 2500.0))
        ins("Услуги", cv("Номер услуги" to 8, "Номер категории" to 4, "Название" to "Замена розетки", "Ед. изм." to "шт", "Цена" to 350.0))
        ins("Услуги", cv("Номер услуги" to 9, "Номер категории" to 4, "Название" to "Прокладка электропроводки", "Ед. изм." to "м.п.", "Цена" to 500.0))
        ins("Услуги", cv("Номер услуги" to 10, "Номер категории" to 5, "Название" to "Укладка плитки", "Ед. изм." to "м2", "Цена" to 1200.0))

        // Материалы (8)
        ins("Материалы", cv("Номер материала" to 1, "Название" to "Штукатурка гипсовая", "Ед. изм." to "мешок", "Цена" to 420.0, "Остаток" to 50))
        ins("Материалы", cv("Номер материала" to 2, "Название" to "Обои виниловые", "Ед. изм." to "рулон", "Цена" to 1200.0, "Остаток" to 30))
        ins("Материалы", cv("Номер материала" to 3, "Название" to "Ламинат 33 класс", "Ед. изм." to "м2", "Цена" to 950.0, "Остаток" to 120))
        ins("Материалы", cv("Номер материала" to 4, "Название" to "Краска водоэмульсионная", "Ед. изм." to "ведро", "Цена" to 1800.0, "Остаток" to 20))
        ins("Материалы", cv("Номер материала" to 5, "Название" to "Кабель ВВГ 3x2.5", "Ед. изм." to "м", "Цена" to 85.0, "Остаток" to 500))
        ins("Материалы", cv("Номер материала" to 6, "Название" to "Розетка с заземлением", "Ед. изм." to "шт", "Цена" to 250.0, "Остаток" to 100))
        ins("Материалы", cv("Номер материала" to 7, "Название" to "Плитка керамическая", "Ед. изм." to "м2", "Цена" to 1100.0, "Остаток" to 80))
        ins("Материалы", cv("Номер материала" to 8, "Название" to "Смеситель для ванной", "Ед. изм." to "шт", "Цена" to 3200.0, "Остаток" to 15))

        // Заказы (6)
        ins("Заказы", cv("Номер заказа" to 1, "Номер клиента" to 1, "Номер бригадира" to 1, "Адрес" to "г. Казань, ул. Ленина, 10-45", "Дата создания" to "2026-03-01", "Начало работ" to "2026-03-05", "Конец работ" to "2026-03-25", "Непредвиденные расходы" to 5000.0, "Статус" to "В работе", "Сумма" to 85000.0))
        ins("Заказы", cv("Номер заказа" to 2, "Номер клиента" to 2, "Номер бригадира" to 2, "Адрес" to "г. Казань, пр. Победы, 25-12", "Дата создания" to "2026-03-10", "Начало работ" to "2026-03-12", "Конец работ" to "2026-04-05", "Непредвиденные расходы" to 3000.0, "Статус" to "Новый", "Сумма" to 120000.0))
        ins("Заказы", cv("Номер заказа" to 3, "Номер клиента" to 3, "Номер бригадира" to 3, "Адрес" to "г. Казань, ул. Чистопольская, 5-78", "Дата создания" to "2026-02-15", "Начало работ" to "2026-02-18", "Конец работ" to "2026-03-10", "Непредвиденные расходы" to 0.0, "Статус" to "Завершён", "Сумма" to 64000.0))
        ins("Заказы", cv("Номер заказа" to 4, "Номер клиента" to 4, "Номер бригадира" to 4, "Адрес" to "г. Казань, ул. Декабристов, 183-9", "Дата создания" to "2026-04-02", "Начало работ" to "2026-04-06", "Конец работ" to "2026-04-20", "Непредвиденные расходы" to 2500.0, "Статус" to "В работе", "Сумма" to 48500.0))
        ins("Заказы", cv("Номер заказа" to 5, "Номер клиента" to 5, "Номер бригадира" to 5, "Адрес" to "г. Казань, ул. Адоратского, 12-34", "Дата создания" to "2026-04-10", "Начало работ" to "2026-04-15", "Конец работ" to "2026-05-02", "Непредвиденные расходы" to 1500.0, "Статус" to "Новый", "Сумма" to 37200.0))
        ins("Заказы", cv("Номер заказа" to 6, "Номер клиента" to 6, "Номер бригадира" to 2, "Адрес" to "г. Казань, ул. Кремлёвская, 2-15", "Дата создания" to "2026-01-20", "Начало работ" to "2026-01-25", "Конец работ" to "2026-02-20", "Непредвиденные расходы" to 7000.0, "Статус" to "Завершён", "Сумма" to 156000.0))

        // Позиции заказа (15)
        ins("Позиции заказа", cv("Номер позиции" to 1, "Номер заказа" to 1, "Номер услуги" to 2, "Количество" to 40, "Цена" to 650.0))
        ins("Позиции заказа", cv("Номер позиции" to 2, "Номер заказа" to 1, "Номер услуги" to 3, "Количество" to 40, "Цена" to 450.0))
        ins("Позиции заказа", cv("Номер позиции" to 3, "Номер заказа" to 1, "Номер услуги" to 4, "Количество" to 35, "Цена" to 700.0))
        ins("Позиции заказа", cv("Номер позиции" to 4, "Номер заказа" to 2, "Номер услуги" to 1, "Количество" to 50, "Цена" to 350.0))
        ins("Позиции заказа", cv("Номер позиции" to 5, "Номер заказа" to 2, "Номер услуги" to 2, "Количество" to 50, "Цена" to 650.0))
        ins("Позиции заказа", cv("Номер позиции" to 6, "Номер заказа" to 2, "Номер услуги" to 5, "Количество" to 50, "Цена" to 400.0))
        ins("Позиции заказа", cv("Номер позиции" to 7, "Номер заказа" to 3, "Номер услуги" to 3, "Количество" to 30, "Цена" to 450.0))
        ins("Позиции заказа", cv("Номер позиции" to 8, "Номер заказа" to 3, "Номер услуги" to 8, "Количество" to 10, "Цена" to 350.0))
        ins("Позиции заказа", cv("Номер позиции" to 9, "Номер заказа" to 3, "Номер услуги" to 6, "Количество" to 2, "Цена" to 1500.0))
        ins("Позиции заказа", cv("Номер позиции" to 10, "Номер заказа" to 4, "Номер услуги" to 6, "Количество" to 2, "Цена" to 1500.0))
        ins("Позиции заказа", cv("Номер позиции" to 11, "Номер заказа" to 4, "Номер услуги" to 7, "Количество" to 1, "Цена" to 2500.0))
        ins("Позиции заказа", cv("Номер позиции" to 12, "Номер заказа" to 5, "Номер услуги" to 9, "Количество" to 40, "Цена" to 500.0))
        ins("Позиции заказа", cv("Номер позиции" to 13, "Номер заказа" to 5, "Номер услуги" to 8, "Количество" to 12, "Цена" to 350.0))
        ins("Позиции заказа", cv("Номер позиции" to 14, "Номер заказа" to 6, "Номер услуги" to 10, "Количество" to 60, "Цена" to 1200.0))
        ins("Позиции заказа", cv("Номер позиции" to 15, "Номер заказа" to 6, "Номер услуги" to 2, "Количество" to 55, "Цена" to 650.0))

        // Расход материалов (10)
        ins("Расход материалов", cv("Номер расхода" to 1, "Номер заказа" to 1, "Номер материала" to 1, "Количество" to 15, "Цена" to 420.0))
        ins("Расход материалов", cv("Номер расхода" to 2, "Номер заказа" to 1, "Номер материала" to 2, "Количество" to 12, "Цена" to 1200.0))
        ins("Расход материалов", cv("Номер расхода" to 3, "Номер заказа" to 1, "Номер материала" to 3, "Количество" to 35, "Цена" to 950.0))
        ins("Расход материалов", cv("Номер расхода" to 4, "Номер заказа" to 2, "Номер материала" to 1, "Количество" to 20, "Цена" to 420.0))
        ins("Расход материалов", cv("Номер расхода" to 5, "Номер заказа" to 2, "Номер материала" to 4, "Количество" to 5, "Цена" to 1800.0))
        ins("Расход материалов", cv("Номер расхода" to 6, "Номер заказа" to 3, "Номер материала" to 2, "Количество" to 8, "Цена" to 1200.0))
        ins("Расход материалов", cv("Номер расхода" to 7, "Номер заказа" to 3, "Номер материала" to 6, "Количество" to 10, "Цена" to 250.0))
        ins("Расход материалов", cv("Номер расхода" to 8, "Номер заказа" to 4, "Номер материала" to 8, "Количество" to 2, "Цена" to 3200.0))
        ins("Расход материалов", cv("Номер расхода" to 9, "Номер заказа" to 5, "Номер материала" to 5, "Количество" to 60, "Цена" to 85.0))
        ins("Расход материалов", cv("Номер расхода" to 10, "Номер заказа" to 6, "Номер материала" to 7, "Количество" to 60, "Цена" to 1100.0))

        // Образцы ремонта (6)
        ins("Образцы ремонта", cv("Номер образца" to 1, "Номер услуги" to 3, "Путь к файлу" to "https://images.unsplash.com/photo-1618221195710-dd6b41faaea6?w=800", "Описание" to "Поклейка обоев в гостиной"))
        ins("Образцы ремонта", cv("Номер образца" to 2, "Номер услуги" to 4, "Путь к файлу" to "https://images.unsplash.com/photo-1600585154526-990dced4db0d?w=800", "Описание" to "Укладка ламината в спальне"))
        ins("Образцы ремонта", cv("Номер образца" to 3, "Номер услуги" to 2, "Путь к файлу" to "https://images.unsplash.com/photo-1505691938895-1758d7feb511?w=800", "Описание" to "Выравнивание стен под покраску"))
        ins("Образцы ремонта", cv("Номер образца" to 4, "Номер услуги" to 5, "Путь к файлу" to "https://images.unsplash.com/photo-1484154218962-a197022b5858?w=800", "Описание" to "Покраска потолка на кухне"))
        ins("Образцы ремонта", cv("Номер образца" to 5, "Номер услуги" to 10, "Путь к файлу" to "https://images.unsplash.com/photo-1523413363574-c30aa1c2a516?w=800", "Описание" to "Укладка плитки в ванной"))
        ins("Образцы ремонта", cv("Номер образца" to 6, "Номер услуги" to 9, "Путь к файлу" to "https://images.unsplash.com/photo-1621905251189-08b45d6a269e?w=800", "Описание" to "Прокладка электропроводки в квартире"))

        // Фотографии (6)
        ins("Фотографии", cv("Номер фото" to 1, "Номер заказа" to 3, "Номер услуги" to 3, "Путь к файлу" to "https://images.unsplash.com/photo-1618221195710-dd6b41faaea6?w=800"))
        ins("Фотографии", cv("Номер фото" to 2, "Номер заказа" to 3, "Номер услуги" to 8, "Путь к файлу" to "https://images.unsplash.com/photo-1621905251189-08b45d6a269e?w=800"))
        ins("Фотографии", cv("Номер фото" to 3, "Номер заказа" to 1, "Номер услуги" to 4, "Путь к файлу" to "https://images.unsplash.com/photo-1600585154526-990dced4db0d?w=800"))
        ins("Фотографии", cv("Номер фото" to 4, "Номер заказа" to 6, "Номер услуги" to 10, "Путь к файлу" to "https://images.unsplash.com/photo-1523413363574-c30aa1c2a516?w=800"))
        ins("Фотографии", cv("Номер фото" to 5, "Номер заказа" to 2, "Номер услуги" to 5, "Путь к файлу" to "https://images.unsplash.com/photo-1484154218962-a197022b5858?w=800"))
        ins("Фотографии", cv("Номер фото" to 6, "Номер заказа" to 4, "Номер услуги" to 6, "Путь к файлу" to "https://images.unsplash.com/photo-1584622650111-993a426fbf0a?w=800"))

        // Документы (5)
        ins("Документы", cv("Номер документа" to 1, "Номер заказа" to 1, "Тип документа" to "Смета", "Дата формирования" to "2026-03-02", "Путь к файлу" to "/documents/smeta_1.pdf"))
        ins("Документы", cv("Номер документа" to 2, "Номер заказа" to 1, "Тип документа" to "Договор", "Дата формирования" to "2026-03-01", "Путь к файлу" to "/documents/dogovor_1.pdf"))
        ins("Документы", cv("Номер документа" to 3, "Номер заказа" to 3, "Тип документа" to "Акт выполненных работ", "Дата формирования" to "2026-03-10", "Путь к файлу" to "/documents/akt_3.pdf"))
        ins("Документы", cv("Номер документа" to 4, "Номер заказа" to 2, "Тип документа" to "Смета", "Дата формирования" to "2026-03-11", "Путь к файлу" to "/documents/smeta_2.pdf"))
        ins("Документы", cv("Номер документа" to 5, "Номер заказа" to 6, "Тип документа" to "Акт выполненных работ", "Дата формирования" to "2026-02-20", "Путь к файлу" to "/documents/akt_6.pdf"))
    }

    // ---------- helpers ----------
    private fun nextId(table: String, idCol: String): Int {
        readableDatabase.rawQuery("SELECT COALESCE(MAX([$idCol]),0)+1 FROM [$table]", null).use { c ->
            c.moveToFirst(); return c.getInt(0)
        }
    }

    // Clients
    fun getClients(): List<ClientEntity> = readableDatabase.rawQuery("SELECT * FROM [Клиенты] ORDER BY [ФИО]", null).use { c ->
        val list = mutableListOf<ClientEntity>()
        while (c.moveToNext()) list += ClientEntity(c.getInt(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4))
        list
    }
    fun getClient(id: Int): ClientEntity? = readableDatabase.rawQuery("SELECT * FROM [Клиенты] WHERE [Номер клиента]=?", arrayOf(id.toString())).use { c ->
        if (c.moveToFirst()) ClientEntity(c.getInt(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)) else null
    }
    fun upsertClient(id: Int?, fullName: String, phone: String, email: String, address: String) {
        val db = writableDatabase
        val values = cv("ФИО" to fullName, "Телефон" to phone, "Почта" to email, "Адрес" to address)
        if (id == null) {
            val newId = nextId("Клиенты", "Номер клиента")
            values.put("[Номер клиента]", newId)
            db.insertOrThrow("Клиенты", null, values)
        } else {
            db.update("Клиенты", values, "[Номер клиента]=?", arrayOf(id.toString()))
        }
        notifyChanged()
    }
    fun deleteClient(id: Int) { writableDatabase.delete("Клиенты", "[Номер клиента]=?", arrayOf(id.toString())); notifyChanged() }

    // Brigadiers
    fun getBrigadiers(): List<BrigadierEntity> = readableDatabase.rawQuery("SELECT * FROM [Бригадиры] ORDER BY [ФИО]", null).use { c ->
        val list = mutableListOf<BrigadierEntity>()
        while (c.moveToNext()) list += BrigadierEntity(c.getInt(0), c.getString(1), c.getString(2), c.getInt(3), c.getString(4))
        list
    }
    fun upsertBrigadier(id: Int?, fullName: String, position: String, deductionPercent: Int, phone: String) {
        val db = writableDatabase
        val values = cv("ФИО" to fullName, "Должность" to position, "Процент отчисления" to deductionPercent, "Телефон" to phone)
        if (id == null) {
            val newId = nextId("Бригадиры", "Номер бригадира")
            values.put("[Номер бригадира]", newId)
            db.insertOrThrow("Бригадиры", null, values)
        } else {
            db.update("Бригадиры", values, "[Номер бригадира]=?", arrayOf(id.toString()))
        }
        notifyChanged()
    }
    fun deleteBrigadier(id: Int) { writableDatabase.delete("Бригадиры", "[Номер бригадира]=?", arrayOf(id.toString())); notifyChanged() }

    // Categories
    fun getCategories(): List<ServiceCategoryEntity> = readableDatabase.rawQuery("SELECT * FROM [Категории услуг] ORDER BY [Название]", null).use { c ->
        val list = mutableListOf<ServiceCategoryEntity>()
        while (c.moveToNext()) list += ServiceCategoryEntity(c.getInt(0), c.getString(1))
        list
    }
    fun upsertCategory(id: Int?, name: String) {
        val db = writableDatabase
        val values = cv("Название" to name)
        if (id == null) {
            val newId = nextId("Категории услуг", "Номер категории")
            values.put("[Номер категории]", newId)
            db.insertOrThrow("[Категории услуг]", null, values)
        } else {
            db.update("[Категории услуг]", values, "[Номер категории]=?", arrayOf(id.toString()))
        }
        notifyChanged()
    }
    fun deleteCategory(id: Int) { writableDatabase.delete("[Категории услуг]", "[Номер категории]=?", arrayOf(id.toString())); notifyChanged() }

    // Services
    fun getServices(): List<ServiceWithCategory> = readableDatabase.rawQuery(
        """SELECT s.[Номер услуги], s.[Номер категории], c.[Название], s.[Название], s.[Ед. изм.], s.[Цена]
           FROM [Услуги] s JOIN [Категории услуг] c ON c.[Номер категории]=s.[Номер категории]
           ORDER BY c.[Название], s.[Название]""".trimIndent(), null
    ).use { c ->
        val list = mutableListOf<ServiceWithCategory>()
        while (c.moveToNext()) list += ServiceWithCategory(c.getInt(0), c.getInt(1), c.getString(2), c.getString(3), c.getString(4), c.getDouble(5))
        list
    }
    fun getService(id: Int): ServiceEntity? = readableDatabase.rawQuery("SELECT * FROM [Услуги] WHERE [Номер услуги]=?", arrayOf(id.toString())).use { c ->
        if (c.moveToFirst()) ServiceEntity(c.getInt(0), c.getInt(1), c.getString(2), c.getString(3), c.getDouble(4)) else null
    }
    fun upsertService(id: Int?, categoryId: Int, name: String, unit: String, price: Double) {
        val db = writableDatabase
        val values = cv("Номер категории" to categoryId, "Название" to name, "Ед. изм." to unit, "Цена" to price)
        if (id == null) {
            val newId = nextId("Услуги", "Номер услуги")
            values.put("[Номер услуги]", newId)
            db.insertOrThrow("Услуги", null, values)
        } else {
            db.update("Услуги", values, "[Номер услуги]=?", arrayOf(id.toString()))
        }
        notifyChanged()
    }
    fun deleteService(id: Int) { writableDatabase.delete("Услуги", "[Номер услуги]=?", arrayOf(id.toString())); notifyChanged() }

    // Materials
    fun getMaterials(): List<MaterialEntity> = readableDatabase.rawQuery("SELECT * FROM [Материалы] ORDER BY [Название]", null).use { c ->
        val list = mutableListOf<MaterialEntity>()
        while (c.moveToNext()) list += MaterialEntity(c.getInt(0), c.getString(1), c.getString(2), c.getDouble(3), c.getInt(4))
        list
    }
    fun getMaterial(id: Int): MaterialEntity? = readableDatabase.rawQuery("SELECT * FROM [Материалы] WHERE [Номер материала]=?", arrayOf(id.toString())).use { c ->
        if (c.moveToFirst()) MaterialEntity(c.getInt(0), c.getString(1), c.getString(2), c.getDouble(3), c.getInt(4)) else null
    }
    fun upsertMaterial(id: Int?, name: String, unit: String, price: Double, stock: Int) {
        val db = writableDatabase
        val values = cv("Название" to name, "Ед. изм." to unit, "Цена" to price, "Остаток" to stock)
        if (id == null) {
            val newId = nextId("Материалы", "Номер материала")
            values.put("[Номер материала]", newId)
            db.insertOrThrow("Материалы", null, values)
        } else {
            db.update("Материалы", values, "[Номер материала]=?", arrayOf(id.toString()))
        }
        notifyChanged()
    }
    fun deleteMaterial(id: Int) { writableDatabase.delete("Материалы", "[Номер материала]=?", arrayOf(id.toString())); notifyChanged() }

    // Orders
    fun getOrders(): List<OrderWithNames> = readableDatabase.rawQuery(
        """SELECT o.[Номер заказа], o.[Номер клиента], o.[Номер бригадира], c.[ФИО], b.[ФИО], o.[Адрес],
                  o.[Дата создания], o.[Начало работ], o.[Конец работ], o.[Непредвиденные расходы], o.[Статус], o.[Сумма]
           FROM [Заказы] o
           JOIN [Клиенты] c ON c.[Номер клиента]=o.[Номер клиента]
           JOIN [Бригадиры] b ON b.[Номер бригадира]=o.[Номер бригадира]
           ORDER BY o.[Дата создания] DESC, o.[Номер заказа] DESC""".trimIndent(), null
    ).use { c ->
        val list = mutableListOf<OrderWithNames>()
        while (c.moveToNext()) list += OrderWithNames(c.getInt(0), c.getInt(1), c.getInt(2), c.getString(3), c.getString(4), c.getString(5), c.getString(6), c.getString(7), c.getString(8), c.getDouble(9), c.getString(10), c.getDouble(11))
        list
    }
    fun getOrder(id: Int): OrderWithNames? = readableDatabase.rawQuery(
        """SELECT o.[Номер заказа], o.[Номер клиента], o.[Номер бригадира], c.[ФИО], b.[ФИО], o.[Адрес],
                  o.[Дата создания], o.[Начало работ], o.[Конец работ], o.[Непредвиденные расходы], o.[Статус], o.[Сумма]
           FROM [Заказы] o
           JOIN [Клиенты] c ON c.[Номер клиента]=o.[Номер клиента]
           JOIN [Бригадиры] b ON b.[Номер бригадира]=o.[Номер бригадира]
           WHERE o.[Номер заказа]=?""".trimIndent(), arrayOf(id.toString())
    ).use { c -> if (c.moveToFirst()) OrderWithNames(c.getInt(0), c.getInt(1), c.getInt(2), c.getString(3), c.getString(4), c.getString(5), c.getString(6), c.getString(7), c.getString(8), c.getDouble(9), c.getString(10), c.getDouble(11)) else null }

    fun getOrderEntity(id: Int): OrderEntity? = readableDatabase.rawQuery("SELECT * FROM [Заказы] WHERE [Номер заказа]=?", arrayOf(id.toString())).use { c ->
        if (c.moveToFirst()) OrderEntity(c.getInt(0), c.getInt(1), c.getInt(2), c.getString(3), c.getString(4), c.getString(5), c.getString(6), c.getDouble(7), c.getString(8), c.getDouble(9)) else null
    }

    fun upsertOrder(id: Int?, clientId: Int, brigadierId: Int, address: String, created: String, start: String, end: String, unforeseen: Double, status: String, total: Double): Int {
        val db = writableDatabase
        val values = cv(
            "Номер клиента" to clientId,
            "Номер бригадира" to brigadierId,
            "Адрес" to address,
            "Дата создания" to created,
            "Начало работ" to start,
            "Конец работ" to end,
            "Непредвиденные расходы" to unforeseen,
            "Статус" to status,
            "Сумма" to total
        )
        val orderId: Int
        if (id == null) {
            orderId = nextId("Заказы", "Номер заказа")
            values.put("[Номер заказа]", orderId)
            db.insertOrThrow("Заказы", null, values)
        } else {
            orderId = id
            db.update("Заказы", values, "[Номер заказа]=?", arrayOf(id.toString()))
        }
        notifyChanged()
        return orderId
    }
    fun deleteOrder(id: Int) { writableDatabase.delete("Заказы", "[Номер заказа]=?", arrayOf(id.toString())); notifyChanged() }
    fun updateOrderStatus(id: Int, status: String) {
        val values = cv("Статус" to status)
        writableDatabase.update("Заказы", values, "[Номер заказа]=?", arrayOf(id.toString())); notifyChanged()
    }

    fun getPositions(orderId: Int): List<OrderPositionDetail> = readableDatabase.rawQuery(
        """SELECT p.[Номер позиции], p.[Номер заказа], p.[Номер услуги], s.[Название], s.[Ед. изм.], p.[Количество], p.[Цена]
           FROM [Позиции заказа] p JOIN [Услуги] s ON s.[Номер услуги]=p.[Номер услуги]
           WHERE p.[Номер заказа]=? ORDER BY p.[Номер позиции]""".trimIndent(), arrayOf(orderId.toString())
    ).use { c -> mutableListOf<OrderPositionDetail>().also { list -> while (c.moveToNext()) list += OrderPositionDetail(c.getInt(0), c.getInt(1), c.getInt(2), c.getString(3), c.getString(4), c.getInt(5), c.getDouble(6)) } }

    fun getMaterialUsages(orderId: Int): List<MaterialUsageDetail> = readableDatabase.rawQuery(
        """SELECT u.[Номер расхода], u.[Номер заказа], u.[Номер материала], m.[Название], m.[Ед. изм.], u.[Количество], u.[Цена]
           FROM [Расход материалов] u JOIN [Материалы] m ON m.[Номер материала]=u.[Номер материала]
           WHERE u.[Номер заказа]=? ORDER BY u.[Номер расхода]""".trimIndent(), arrayOf(orderId.toString())
    ).use { c -> mutableListOf<MaterialUsageDetail>().also { list -> while (c.moveToNext()) list += MaterialUsageDetail(c.getInt(0), c.getInt(1), c.getInt(2), c.getString(3), c.getString(4), c.getInt(5), c.getDouble(6)) } }

    fun addPosition(orderId: Int, serviceId: Int, quantity: Int, price: Double) {
        val values = cv(
            "Номер позиции" to nextId("Позиции заказа", "Номер позиции"),
            "Номер заказа" to orderId,
            "Номер услуги" to serviceId,
            "Количество" to quantity,
            "Цена" to price
        )
        writableDatabase.insertOrThrow("[Позиции заказа]", null, values)
        recalcTotal(orderId)
        notifyChanged()
    }
    fun deletePosition(positionId: Int) {
        val orderId = readableDatabase.rawQuery("SELECT [Номер заказа] FROM [Позиции заказа] WHERE [Номер позиции]=?", arrayOf(positionId.toString())).use { c -> if (c.moveToFirst()) c.getInt(0) else null }
        writableDatabase.delete("[Позиции заказа]", "[Номер позиции]=?", arrayOf(positionId.toString()))
        orderId?.let { recalcTotal(it) }
        notifyChanged()
    }
    fun addMaterialUsage(orderId: Int, materialId: Int, quantity: Int, price: Double) {
        val values = cv(
            "Номер расхода" to nextId("Расход материалов", "Номер расхода"),
            "Номер заказа" to orderId,
            "Номер материала" to materialId,
            "Количество" to quantity,
            "Цена" to price
        )
        writableDatabase.insertOrThrow("[Расход материалов]", null, values)
        recalcTotal(orderId)
        notifyChanged()
    }
    fun deleteMaterialUsage(usageId: Int) {
        val orderId = readableDatabase.rawQuery("SELECT [Номер заказа] FROM [Расход материалов] WHERE [Номер расхода]=?", arrayOf(usageId.toString())).use { c -> if (c.moveToFirst()) c.getInt(0) else null }
        writableDatabase.delete("[Расход материалов]", "[Номер расхода]=?", arrayOf(usageId.toString()))
        orderId?.let { recalcTotal(it) }
        notifyChanged()
    }

    fun recalcTotal(orderId: Int) {
        val db = writableDatabase
        val services = readableDatabase.rawQuery("SELECT COALESCE(SUM([Количество]*[Цена]),0) FROM [Позиции заказа] WHERE [Номер заказа]=?", arrayOf(orderId.toString())).use { c -> c.moveToFirst(); c.getDouble(0) }
        val mats = readableDatabase.rawQuery("SELECT COALESCE(SUM([Количество]*[Цена]),0) FROM [Расход материалов] WHERE [Номер заказа]=?", arrayOf(orderId.toString())).use { c -> c.moveToFirst(); c.getDouble(0) }
        val unforeseen = readableDatabase.rawQuery("SELECT [Непредвиденные расходы] FROM [Заказы] WHERE [Номер заказа]=?", arrayOf(orderId.toString())).use { c -> if (c.moveToFirst()) c.getDouble(0) else 0.0 }
        val values = cv("Сумма" to services + mats + unforeseen)
        db.update("Заказы", values, "[Номер заказа]=?", arrayOf(orderId.toString()))
    }

    // Documents
    fun getDocuments(): List<DocumentEntity> = readableDatabase.rawQuery(
        """SELECT [Номер документа],[Номер заказа],[Тип документа],[Дата формирования],[Путь к файлу] FROM [Документы] ORDER BY [Дата формирования] DESC""".trimIndent(), null
    ).use { c -> mutableListOf<DocumentEntity>().also { list -> while (c.moveToNext()) list += DocumentEntity(c.getInt(0), c.getInt(1), c.getString(2), c.getString(3), c.getString(4)) } }

    // Repair samples
    fun getRepairSamples(): List<RepairSampleEntity> = readableDatabase.rawQuery(
        """SELECT r.[Номер образца], r.[Номер услуги], r.[Путь к файлу], r.[Описание]
           FROM [Образцы ремонта] r ORDER BY r.[Номер образца] DESC""".trimIndent(), null
    ).use { c -> mutableListOf<RepairSampleEntity>().also { list -> while (c.moveToNext()) list += RepairSampleEntity(c.getInt(0), c.getInt(1), c.getString(2), c.getString(3)) } }

    // Photos
    fun getPhotos(): List<PhotoWithContext> = readableDatabase.rawQuery(
        """SELECT p.[Номер фото], p.[Номер заказа], p.[Номер услуги], p.[Путь к файлу], o.[Адрес], s.[Название]
           FROM [Фотографии] p
           JOIN [Заказы] o ON o.[Номер заказа]=p.[Номер заказа]
           JOIN [Услуги] s ON s.[Номер услуги]=p.[Номер услуги]
           ORDER BY p.[Номер фото] DESC""".trimIndent(), null
    ).use { c -> mutableListOf<PhotoWithContext>().also { list -> while (c.moveToNext()) list += PhotoWithContext(c.getInt(0), c.getInt(1), c.getInt(2), c.getString(3), c.getString(4), c.getString(5)) } }

    companion object {
        private const val TAG = "AppDatabase"
        private const val DB_NAME = "stroy_data_v2.db"
        private const val DB_VERSION = 1
        @Volatile private var INSTANCE: AppDatabase? = null
        fun get(context: Context): AppDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: AppDatabase(context).also { INSTANCE = it }
        }
    }
}
