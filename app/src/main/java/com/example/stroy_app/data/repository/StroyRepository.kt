package com.example.stroy_app.data.repository

import com.example.stroy_app.data.db.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class StroyRepository(private val db: AppDatabase) {

    fun observeClients(): Flow<List<ClientEntity>> = db.observe { db.getClients() }
    fun observeBrigadiers(): Flow<List<BrigadierEntity>> = db.observe { db.getBrigadiers() }
    fun observeServices(): Flow<List<ServiceWithCategory>> = db.observe { db.getServices() }
    fun observeCategories(): Flow<List<ServiceCategoryEntity>> = db.observe { db.getCategories() }
    fun observeMaterials(): Flow<List<MaterialEntity>> = db.observe { db.getMaterials() }
    fun observeOrders(): Flow<List<OrderWithNames>> = db.observe { db.getOrders() }
    fun observeOrder(id: Int): Flow<OrderWithNames?> = db.observe { db.getOrder(id) }
    fun observePositions(orderId: Int): Flow<List<OrderPositionDetail>> = db.observe { db.getPositions(orderId) }
    fun observeMaterialUsages(orderId: Int): Flow<List<MaterialUsageDetail>> = db.observe { db.getMaterialUsages(orderId) }
    fun observePhotos(): Flow<List<PhotoWithContext>> = db.observe { db.getPhotos() }
    fun observeDocuments(): Flow<List<DocumentEntity>> = db.observe { db.getDocuments() }
    fun observeRepairSamples(): Flow<List<RepairSampleEntity>> = db.observe { db.getRepairSamples() }

    suspend fun getClient(id: Int) = withContext(Dispatchers.IO) { db.getClient(id) }
    suspend fun getService(id: Int) = withContext(Dispatchers.IO) { db.getService(id) }
    suspend fun getMaterial(id: Int) = withContext(Dispatchers.IO) { db.getMaterial(id) }
    suspend fun getOrderEntity(id: Int) = withContext(Dispatchers.IO) { db.getOrderEntity(id) }

    suspend fun saveClient(id: Int?, fullName: String, phone: String, email: String, address: String) =
        withContext(Dispatchers.IO) { db.upsertClient(id, fullName, phone, email, address) }
    suspend fun deleteClient(id: Int) = withContext(Dispatchers.IO) { db.deleteClient(id) }

    suspend fun saveBrigadier(id: Int?, fullName: String, position: String, deductionPercent: Int, phone: String) =
        withContext(Dispatchers.IO) { db.upsertBrigadier(id, fullName, position, deductionPercent, phone) }
    suspend fun deleteBrigadier(id: Int) = withContext(Dispatchers.IO) { db.deleteBrigadier(id) }

    suspend fun saveCategory(id: Int?, name: String) = withContext(Dispatchers.IO) { db.upsertCategory(id, name) }
    suspend fun deleteCategory(id: Int) = withContext(Dispatchers.IO) { db.deleteCategory(id) }

    suspend fun saveService(id: Int?, categoryId: Int, name: String, unit: String, price: Double) =
        withContext(Dispatchers.IO) { db.upsertService(id, categoryId, name, unit, price) }
    suspend fun deleteService(id: Int) = withContext(Dispatchers.IO) { db.deleteService(id) }

    suspend fun saveMaterial(id: Int?, name: String, unit: String, price: Double, stock: Int) =
        withContext(Dispatchers.IO) { db.upsertMaterial(id, name, unit, price, stock) }
    suspend fun deleteMaterial(id: Int) = withContext(Dispatchers.IO) { db.deleteMaterial(id) }

    suspend fun saveOrder(
        id: Int?, clientId: Int, brigadierId: Int, address: String,
        created: String, start: String, end: String, unforeseen: Double, status: String, total: Double
    ): Int = withContext(Dispatchers.IO) { db.upsertOrder(id, clientId, brigadierId, address, created, start, end, unforeseen, status, total) }

    suspend fun deleteOrder(id: Int) = withContext(Dispatchers.IO) { db.deleteOrder(id) }
    suspend fun updateOrderStatus(id: Int, status: String) = withContext(Dispatchers.IO) { db.updateOrderStatus(id, status) }

    suspend fun addPosition(orderId: Int, serviceId: Int, quantity: Int, price: Double) =
        withContext(Dispatchers.IO) { db.addPosition(orderId, serviceId, quantity, price) }
    suspend fun deletePosition(positionId: Int) = withContext(Dispatchers.IO) { db.deletePosition(positionId) }

    suspend fun addMaterialUsage(orderId: Int, materialId: Int, quantity: Int, price: Double) =
        withContext(Dispatchers.IO) { db.addMaterialUsage(orderId, materialId, quantity, price) }
    suspend fun deleteMaterialUsage(usageId: Int) = withContext(Dispatchers.IO) { db.deleteMaterialUsage(usageId) }

    suspend fun recalcTotal(orderId: Int) = withContext(Dispatchers.IO) { db.recalcTotal(orderId) }
}
