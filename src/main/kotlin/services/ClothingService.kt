package org.delcom.services

import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.util.cio.*
import io.ktor.utils.io.*
import org.delcom.data.AppException
import org.delcom.data.DataResponse
import org.delcom.data.ClothingRequest
import org.delcom.helpers.ServiceHelper
import org.delcom.helpers.ValidatorHelper
import org.delcom.repositories.IClothingRepository
import org.delcom.repositories.IUserRepository
import java.io.File
import java.util.*

class ClothingService(
    private val userRepo: IUserRepository,
    private val clothingRepo: IClothingRepository
) {
    // 1. Ambil Semua (Mendukung Search, Filter Kategori, & Filter Warna)
    suspend fun getAll(call: ApplicationCall) {
        val user = ServiceHelper.getAuthUser(call, userRepo)
        val search = call.request.queryParameters["search"]
        val category = call.request.queryParameters["category"]
        val color = call.request.queryParameters["color"]

        val clothes = clothingRepo.getAll(user.id, search, category, color)

        call.respond(DataResponse(
            "success",
            "Berhasil mengambil daftar pakaian",
            mapOf("clothes" to clothes)
        ))
    }

    // 2. Ambil Berdasarkan ID
    suspend fun getById(call: ApplicationCall) {
        val clothingId = call.parameters["id"] ?: throw AppException(400, "ID tidak valid!")
        val user = ServiceHelper.getAuthUser(call, userRepo)

        val clothing = clothingRepo.getById(clothingId)
        if (clothing == null || clothing.userId != user.id) {
            throw AppException(404, "Data pakaian tidak ditemukan!")
        }

        call.respond(DataResponse("success", "Berhasil", mapOf("clothing" to clothing)))
    }

    // 3. Upload/Ubah Foto Pakaian
    suspend fun putPhoto(call: ApplicationCall) {
        val clothingId = call.parameters["id"] ?: throw AppException(400, "ID tidak valid!")
        val user = ServiceHelper.getAuthUser(call, userRepo)
        val request = ClothingRequest().apply { userId = user.id }

        val multipartData = call.receiveMultipart(formFieldLimit = 1024 * 1024 * 5)
        multipartData.forEachPart { part ->
            if (part is PartData.FileItem) {
                val ext = part.originalFileName?.substringAfterLast('.', "")?.let { ".$it" } ?: ""
                val fileName = UUID.randomUUID().toString() + ext
                val filePath = "uploads/clothing/$fileName"

                val file = File(filePath).apply { parentFile.mkdirs() }
                part.provider().copyAndClose(file.writeChannel())
                request.photoUrl = filePath
            }
            part.dispose()
        }

        if (request.photoUrl == null) throw AppException(400, "Foto gagal diunggah!")

        val old = clothingRepo.getById(clothingId)
        if (old == null || old.userId != user.id) throw AppException(404, "Data tidak ada!")

        // Gunakan data lama untuk field lainnya
        request.name = old.name
        request.category = old.category
        request.color = old.color

        if (clothingRepo.update(user.id, clothingId, request.toEntity())) {
            old.photoUrl?.let { File(it).delete() } // Hapus file lama
            call.respond(DataResponse("success", "Foto berhasil diperbarui", null))
        } else {
            throw AppException(400, "Gagal memperbarui database!")
        }
    }

    // 4. Tambah Pakaian Baru
    suspend fun post(call: ApplicationCall) {
        val user = ServiceHelper.getAuthUser(call, userRepo)
        val request = call.receive<ClothingRequest>().apply { userId = user.id }

        ValidatorHelper(request.toMap()).apply {
            required("name", "Nama pakaian wajib diisi")
            required("category", "Kategori wajib diisi")
            validate()
        }

        val id = clothingRepo.create(request.toEntity())
        call.respond(DataResponse("success", "Berhasil menambah pakaian", mapOf("id" to id)))
    }

    // 5. Update Data (Nama, Kategori, Warna, Deskripsi)
    suspend fun put(call: ApplicationCall) {
        val clothingId = call.parameters["id"] ?: throw AppException(400, "ID tidak valid!")
        val user = ServiceHelper.getAuthUser(call, userRepo)
        val request = call.receive<ClothingRequest>().apply { userId = user.id }

        ValidatorHelper(request.toMap()).apply {
            required("name", "Nama tidak boleh kosong")
            required("category", "Kategori tidak boleh kosong")
            validate()
        }

        val old = clothingRepo.getById(clothingId)
        if (old == null || old.userId != user.id) throw AppException(404, "Data tidak ada!")

        request.photoUrl = old.photoUrl // Foto tidak diubah lewat route ini

        if (clothingRepo.update(user.id, clothingId, request.toEntity())) {
            call.respond(DataResponse("success", "Data berhasil diubah", null))
        } else {
            throw AppException(400, "Gagal mengubah data!")
        }
    }

    // 6. Hapus Pakaian
    suspend fun delete(call: ApplicationCall) {
        val clothingId = call.parameters["id"] ?: throw AppException(400, "ID tidak valid!")
        val user = ServiceHelper.getAuthUser(call, userRepo)

        val old = clothingRepo.getById(clothingId)
        if (old == null || old.userId != user.id) throw AppException(404, "Data tidak ada!")

        if (clothingRepo.delete(user.id, clothingId)) {
            old.photoUrl?.let { File(it).delete() }
            call.respond(DataResponse("success", "Berhasil dihapus", null))
        }
    }

    // 7. Ambil File Gambar untuk ditampilkan di UI
    suspend fun getPhoto(call: ApplicationCall) {
        val clothingId = call.parameters["id"] ?: throw AppException(400, "ID tidak valid!")
        val item = clothingRepo.getById(clothingId) ?: return call.respond(HttpStatusCode.NotFound)

        val photoPath = item.photoUrl ?: throw AppException(404, "Pakaian ini tidak punya foto")
        val file = File(photoPath)

        if (!file.exists()) throw AppException(404, "File foto tidak ditemukan di server")
        call.respondFile(file)
    }
}