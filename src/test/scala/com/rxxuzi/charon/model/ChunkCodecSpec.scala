package com.rxxuzi.charon.model

import munit.FunSuite
import io.circe.syntax.*
import io.circe.parser.*

class ChunkCodecSpec extends FunSuite {

  test("Chunk encodes to JSON correctly") {
    val chunk = Chunk(
      hash = "abc123",
      fileId = "file-uuid",
      chunkIndex = 5,
      data = "hello world".getBytes("UTF-8")
    )

    val json = chunk.asJson
    val cursor = json.hcursor

    assertEquals(cursor.get[String]("hash").toOption, Some("abc123"))
    assertEquals(cursor.get[String]("fileId").toOption, Some("file-uuid"))
    assertEquals(cursor.get[Int]("chunkIndex").toOption, Some(5))
    assert(cursor.get[String]("data").isRight) // Base64 encoded
  }

  test("Chunk decodes from JSON correctly") {
    val chunk = Chunk(
      hash = "xyz789",
      fileId = "another-file",
      chunkIndex = 0,
      data = Array[Byte](1, 2, 3, 4, 5)
    )

    val json = chunk.asJson
    val decoded = json.as[Chunk]

    assert(decoded.isRight)
    val result = decoded.toOption.get
    assertEquals(result.hash, chunk.hash)
    assertEquals(result.fileId, chunk.fileId)
    assertEquals(result.chunkIndex, chunk.chunkIndex)
    assertEquals(result.data.toSeq, chunk.data.toSeq)
  }

  test("Chunk roundtrip preserves binary data") {
    val binaryData = new Array[Byte](256)
    for (i <- 0 until 256) binaryData(i) = i.toByte

    val chunk = Chunk("binhash", "binfile", 10, binaryData)
    val json = chunk.asJson.noSpaces
    val decoded = parse(json).flatMap(_.as[Chunk])

    assert(decoded.isRight)
    assertEquals(decoded.toOption.get.data.toSeq, binaryData.toSeq)
  }

  test("FileInfo encodes and decodes correctly") {
    val fileInfo = FileInfo(
      id = "file-123",
      name = "document.pdf",
      size = 1024000,
      hash = "sha256hash",
      chunkCount = 4,
      uploadedAt = 1704067200000L,
      uploaderHash = Some("user-abc")
    )

    val json = fileInfo.asJson
    val decoded = json.as[FileInfo]

    assert(decoded.isRight)
    val result = decoded.toOption.get
    assertEquals(result.id, fileInfo.id)
    assertEquals(result.name, fileInfo.name)
    assertEquals(result.size, fileInfo.size)
    assertEquals(result.uploaderHash, fileInfo.uploaderHash)
  }

  test("FileInfo handles None uploaderHash") {
    val fileInfo = FileInfo(
      id = "anon-file",
      name = "anonymous.txt",
      size = 100,
      hash = "hash",
      chunkCount = 1,
      uploadedAt = System.currentTimeMillis(),
      uploaderHash = None
    )

    val decoded = fileInfo.asJson.as[FileInfo]
    assert(decoded.isRight)
    assertEquals(decoded.toOption.get.uploaderHash, None)
  }
}
