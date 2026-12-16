package com.example.stroy_app.data.db

/**
 * Схема локальной БД зеркалирует таблицы из строй.sql (база karamov_stroy, MS SQL).
 * Типы адаптированы под SQLite, имена таблиц и колонок сохранены.
 */

data class BrigadierEntity(
    val id: Int,               // Номер бригадира
    val fullName: String,      // ФИО
    val position: String,      // Должность
    val deductionPercent: Int, // Процент отчисления
    val phone: String          // Телефон
)

data class ClientEntity(
    val id: Int,           // Номер клиента
    val fullName: String,  // ФИО
    val phone: String,     // Телефон
    val email: String,     // Почта
    val address: String    // Адрес
)

data class ServiceCategoryEntity(
    val id: Int,      // Номер категории
    val name: String  // Название
)

data class ServiceEntity(
    val id: Int,         // Номер услуги
    val categoryId: Int, // Номер категории
    val name: String,    // Название
    val unit: String,    // Ед. изм.
    val price: Double    // Цена
)

data class MaterialEntity(
    val id: Int,       // Номер материала
    val name: String,  // Название
    val unit: String,  // Ед. изм.
    val price: Double, // Цена
    val stock: Int     // Остаток
)

data class OrderEntity(
    val id: Int,                 // Номер заказа
    val clientId: Int,           // Номер клиента
    val brigadierId: Int,        // Номер бригадира
    val address: String,         // Адрес
    val createdDate: String,     // Дата создания
    val startDate: String,       // Начало работ
    val endDate: String,         // Конец работ
    val unforeseenExpenses: Double, // Непредвиденные расходы
    val status: String,          // Статус
    val total: Double            // Сумма
)

data class OrderPositionEntity(
    val id: Int,        // Номер позиции
    val orderId: Int,   // Номер заказа
    val serviceId: Int, // Номер услуги
    val quantity: Int,  // Количество
    val price: Double   // Цена
)

data class MaterialUsageEntity(
    val id: Int,         // Номер расхода
    val orderId: Int,    // Номер заказа
    val materialId: Int, // Номер материала
    val quantity: Int,   // Количество
    val price: Double    // Цена
)

data class DocumentEntity(
    val id: Int,           // Номер документа
    val orderId: Int,      // Номер заказа
    val type: String,      // Тип документа
    val createdDate: String, // Дата формирования
    val filePath: String   // Путь к файлу
)

data class RepairSampleEntity(
    val id: Int,          // Номер образца
    val serviceId: Int,   // Номер услуги
    val filePath: String, // Путь к файлу
    val description: String? // Описание
)

data class PhotoEntity(
    val id: Int,         // Номер фото
    val orderId: Int,    // Номер заказа
    val serviceId: Int,  // Номер услуги
    val filePath: String // Путь к файлу
)

/* View models for joined queries */
data class OrderWithNames(
    val id: Int,
    val clientId: Int,
    val brigadierId: Int,
    val clientName: String,
    val brigadierName: String,
    val address: String,
    val createdDate: String,
    val startDate: String,
    val endDate: String,
    val unforeseenExpenses: Double,
    val status: String,
    val total: Double
)

data class ServiceWithCategory(
    val id: Int,
    val categoryId: Int,
    val categoryName: String,
    val name: String,
    val unit: String,
    val price: Double
)

data class OrderPositionDetail(
    val id: Int,
    val orderId: Int,
    val serviceId: Int,
    val serviceName: String,
    val unit: String,
    val quantity: Int,
    val price: Double
)

data class MaterialUsageDetail(
    val id: Int,
    val orderId: Int,
    val materialId: Int,
    val materialName: String,
    val unit: String,
    val quantity: Int,
    val price: Double
)

data class PhotoWithContext(
    val id: Int,
    val orderId: Int,
    val serviceId: Int,
    val filePath: String,
    val orderAddress: String,
    val serviceName: String
)
