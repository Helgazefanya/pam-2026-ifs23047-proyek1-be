package org.delcom.repositories

import org.delcom.dao.ClothingDAO
import org.delcom.entities.Clothing
import org.delcom.helpers.suspendTransaction
import org.delcom.helpers.clothingDAOToModel // Pastikan helper ini sudah disesuaikan namanya
import org.delcom.tables.ClothingTable
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.andWhere
import org.jetbrains.exposed.sql.lowerCase
import java.util.*

class ClothingRepository(private val baseUrl: String) : IClothingRepository {

    override suspend fun getAll(
        userId: String,
        search: String?,
        category: String?,
        color: String?
    ): List<Clothing> = suspendTransaction {
        val query = ClothingTable.selectAll().where {
            ClothingTable.userId eq UUID.fromString(userId)
        }

        // Fitur SEARCH (berdasarkan Nama Pakaian)
        if (!search.isNullOrBlank()) {
            query.andWhere { ClothingTable.name.lowerCase() like "%${search.lowercase()}%" }
        }

        // Fitur FILTER (berdasarkan Kategori)
        if (!category.isNullOrBlank()) {
            query.andWhere { ClothingTable.category eq category }
        }

        // Fitur FILTER (berdasarkan Warna)
        if (!color.isNullOrBlank()) {
            query.andWhere { ClothingTable.color eq color }
        }

        query.orderBy(ClothingTable.createdAt to SortOrder.DESC)
            .map { clothingDAOToModel(ClothingDAO.wrapRow(it), baseUrl) }
    }

    override suspend fun getById(clothingId: String): Clothing? = suspendTransaction {
        ClothingDAO.findById(UUID.fromString(clothingId))?.let {
            clothingDAOToModel(it, baseUrl)
        }
    }

    override suspend fun create(clothing: Clothing): String = suspendTransaction {
        val newId = ClothingTable.insertAndGetId {
            it[userId] = UUID.fromString(clothing.userId)
            it[name] = clothing.name
            it[category] = clothing.category
            it[color] = clothing.color
            it[photoUrl] = clothing.photoUrl
            it[description] = clothing.description
            it[createdAt] = clothing.createdAt
            it[updatedAt] = clothing.updatedAt
        }
        newId.value.toString()
    }

    override suspend fun update(userId: String, clothingId: String, newClothing: Clothing): Boolean = suspendTransaction {
        val found = ClothingDAO.find {
            (ClothingTable.id eq UUID.fromString(clothingId)) and
                    (ClothingTable.userId eq UUID.fromString(userId))
        }.firstOrNull()

        found?.apply {
            name = newClothing.name
            category = newClothing.category
            color = newClothing.color
            description = newClothing.description
            photoUrl = newClothing.photoUrl
            updatedAt = newClothing.updatedAt
        } != null
    }

    override suspend fun delete(userId: String, clothingId: String): Boolean = suspendTransaction {
        ClothingTable.deleteWhere {
            (id eq UUID.fromString(clothingId)) and (this.userId eq UUID.fromString(userId))
        } > 0
    }
}