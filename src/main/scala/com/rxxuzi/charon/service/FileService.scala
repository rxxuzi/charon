package com.rxxuzi.charon.service

import cats.effect.IO
import cats.implicits.*
import com.rxxuzi.charon.model.{FileInfo, Chunk}
import com.rxxuzi.charon.storage.FileRepository

import java.security.MessageDigest
import java.util.{Base64, UUID}

/**
 * Constants for file handling.
 */
object FileConstants {
  /** Size of each chunk: 256KB */
  val ChunkSize: Int = 256 * 1024

  /** Maximum file size: 300MB */
  val MaxFileSize: Long = 300 * 1024 * 1024
}

/**
 * Progress information for a file download.
 *
 * @param fileId The file identifier
 * @param totalChunks Total number of chunks
 * @param downloadedChunks Number of chunks available
 * @param complete Whether all chunks are available
 */
case class DownloadProgress(
  fileId: String,
  totalChunks: Int,
  downloadedChunks: Long,
  complete: Boolean
)

/**
 * Service for file upload and download operations.
 *
 * Files are split into 256KB chunks for storage and reassembled on download.
 * SHA-256 hashes ensure data integrity.
 *
 * @param fileRepo Repository for file and chunk persistence
 */
class FileService(fileRepo: FileRepository) {

  /**
   * Uploads a file, splitting it into chunks.
   *
   * @param name Original filename
   * @param data File contents
   * @param uploaderHash Optional uploader identifier
   * @return Either an error message or the created FileInfo
   */
  def upload(name: String, data: Array[Byte], uploaderHash: Option[String]): IO[Either[String, FileInfo]] = {
    if (data.length > FileConstants.MaxFileSize) {
      IO.pure(Left(s"File too large. Maximum size is ${FileConstants.MaxFileSize / 1024 / 1024}MB"))
    } else if (data.isEmpty) {
      IO.pure(Left("File is empty"))
    } else {
      for {
        fileId <- IO(UUID.randomUUID().toString)
        fileHash <- IO(computeHash(data))
        chunks <- IO(splitIntoChunks(fileId, data))
        now <- IO(System.currentTimeMillis())
        fileInfo = FileInfo(
          id = fileId,
          name = name,
          size = data.length.toLong,
          hash = fileHash,
          chunkCount = chunks.length,
          uploadedAt = now,
          uploaderHash = uploaderHash
        )
        _ <- fileRepo.save(fileInfo)
        _ <- chunks.traverse(fileRepo.saveChunk)
      } yield Right(fileInfo)
    }
  }

  /**
   * Downloads a file by reassembling its chunks.
   *
   * @param fileId The file identifier
   * @return File contents if found and valid, None otherwise
   */
  def download(fileId: String): IO[Option[Array[Byte]]] = {
    for {
      fileOpt <- fileRepo.findById(fileId)
      result <- fileOpt match {
        case Some(file) =>
          for {
            chunks <- fileRepo.findChunksByFileId(fileId)
            data <- IO {
              if (chunks.length != file.chunkCount) None
              else {
                val sorted = chunks.sortBy(_.chunkIndex)
                val combined = sorted.flatMap(_.data).toArray
                val computedHash = computeHash(combined)
                if (computedHash == file.hash) Some(combined)
                else None
              }
            }
          } yield data
        case None => IO.pure(None)
      }
    } yield result
  }

  /** Gets download progress for a file. */
  def getProgress(fileId: String): IO[Option[DownloadProgress]] = {
    for {
      fileOpt <- fileRepo.findById(fileId)
      progress <- fileOpt match {
        case Some(file) =>
          for {
            count <- fileRepo.countChunks(fileId)
          } yield Some(DownloadProgress(
            fileId = fileId,
            totalChunks = file.chunkCount,
            downloadedChunks = count,
            complete = count == file.chunkCount
          ))
        case None => IO.pure(None)
      }
    } yield progress
  }

  /** Gets file metadata by ID. */
  def getFile(fileId: String): IO[Option[FileInfo]] =
    fileRepo.findById(fileId)

  /** Lists recent files. */
  def listFiles(limit: Int = 50): IO[List[FileInfo]] =
    fileRepo.listFiles(limit)

  /** Deletes a file and its chunks. */
  def deleteFile(fileId: String): IO[Boolean] =
    fileRepo.delete(fileId)

  private def computeHash(data: Array[Byte]): String = {
    val digest = MessageDigest.getInstance("SHA-256")
    val hash = digest.digest(data)
    Base64.getUrlEncoder.withoutPadding().encodeToString(hash)
  }

  private def splitIntoChunks(fileId: String, data: Array[Byte]): List[Chunk] = {
    data.grouped(FileConstants.ChunkSize).zipWithIndex.map { case (chunkData, index) =>
      val chunkHash = computeHash(chunkData)
      Chunk(
        hash = chunkHash,
        fileId = fileId,
        chunkIndex = index,
        data = chunkData
      )
    }.toList
  }
}
