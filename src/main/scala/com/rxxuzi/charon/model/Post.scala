package com.rxxuzi.charon.model

import io.circe.{Decoder, Encoder}
import io.circe.generic.semiauto.*

/**
 * File metadata stored in the database.
 *
 * @param id Unique file identifier
 * @param name Original filename
 * @param size File size in bytes
 * @param hash SHA-256 hash for integrity verification
 * @param chunkCount Number of chunks the file is split into
 * @param uploadedAt Upload timestamp in milliseconds
 * @param uploaderHash Optional uploader identifier
 */
case class FileInfo(
  id: String,
  name: String,
  size: Long,
  hash: String,
  chunkCount: Int,
  uploadedAt: Long,
  uploaderHash: Option[String]
)

object FileInfo {
  given Encoder[FileInfo] = deriveEncoder[FileInfo]
  given Decoder[FileInfo] = deriveDecoder[FileInfo]
}

/**
 * A chunk of file data.
 *
 * Files are split into 256KB chunks for storage and P2P distribution.
 *
 * @param hash SHA-256 hash of chunk data
 * @param fileId Parent file ID
 * @param chunkIndex Position in the file (0-indexed)
 * @param data Chunk binary data
 */
case class Chunk(
  hash: String,
  fileId: String,
  chunkIndex: Int,
  data: Array[Byte]
)

object Chunk {
  import java.util.Base64

  given Encoder[Chunk] = Encoder.instance { chunk =>
    io.circe.Json.obj(
      "hash" -> io.circe.Json.fromString(chunk.hash),
      "fileId" -> io.circe.Json.fromString(chunk.fileId),
      "chunkIndex" -> io.circe.Json.fromInt(chunk.chunkIndex),
      "data" -> io.circe.Json.fromString(Base64.getEncoder.encodeToString(chunk.data))
    )
  }

  given Decoder[Chunk] = Decoder.instance { cursor =>
    for {
      hash <- cursor.get[String]("hash")
      fileId <- cursor.get[String]("fileId")
      chunkIndex <- cursor.get[Int]("chunkIndex")
      dataStr <- cursor.get[String]("data")
    } yield Chunk(hash, fileId, chunkIndex, Base64.getDecoder.decode(dataStr))
  }
}
