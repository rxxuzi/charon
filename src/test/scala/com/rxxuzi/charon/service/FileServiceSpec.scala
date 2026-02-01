package com.rxxuzi.charon.service

import cats.effect.IO
import munit.CatsEffectSuite
import com.rxxuzi.charon.model.{FileInfo, Chunk}
import com.rxxuzi.charon.storage.FileRepository
import com.rxxuzi.charon.core.Config
import com.rxxuzi.charon.storage.Database

import java.nio.file.{Files, Path}
import java.util.UUID

class FileServiceSpec extends CatsEffectSuite {

  private def withTestDb[A](f: FileService => IO[A]): IO[A] = {
    val tempDir = Files.createTempDirectory("charon-test")
    val config = Config.default.copy(dataDir = tempDir)
    val db = new Database(config)

    for {
      _ <- db.initialize()
      fileRepo = new FileRepository(db)
      fileService = new FileService(fileRepo)
      result <- f(fileService)
      _ <- IO(Files.deleteIfExists(config.dbPath))
      _ <- IO(Files.deleteIfExists(tempDir))
    } yield result
  }

  test("upload creates file with correct metadata") {
    withTestDb { service =>
      val testData = "Hello, Charon!".getBytes("UTF-8")

      for {
        result <- service.upload("test.txt", testData, Some("user123"))
        _ = assert(result.isRight)
        file = result.toOption.get
        _ = assertEquals(file.name, "test.txt")
        _ = assertEquals(file.size, testData.length.toLong)
        _ = assertEquals(file.chunkCount, 1) // small file = 1 chunk
        _ = assert(file.uploaderHash.contains("user123"))
      } yield ()
    }
  }

  test("upload rejects empty files") {
    withTestDb { service =>
      for {
        result <- service.upload("empty.txt", Array.empty[Byte], None)
        _ = assert(result.isLeft)
        _ = assert(result.left.toOption.get.contains("empty"))
      } yield ()
    }
  }

  test("upload rejects files exceeding max size") {
    withTestDb { service =>
      val largeData = new Array[Byte]((FileConstants.MaxFileSize + 1).toInt)

      for {
        result <- service.upload("large.bin", largeData, None)
        _ = assert(result.isLeft)
        _ = assert(result.left.toOption.get.contains("too large"))
      } yield ()
    }
  }

  test("upload splits file into correct number of chunks") {
    withTestDb { service =>
      // Create data that spans 3 chunks (256KB * 2.5)
      val dataSize = (FileConstants.ChunkSize * 2.5).toInt
      val testData = new Array[Byte](dataSize)
      scala.util.Random.nextBytes(testData)

      for {
        result <- service.upload("multi-chunk.bin", testData, None)
        _ = assert(result.isRight)
        file = result.toOption.get
        _ = assertEquals(file.chunkCount, 3) // ceil(2.5) = 3 chunks
      } yield ()
    }
  }

  test("download returns original data") {
    withTestDb { service =>
      val testData = "Test content for download verification".getBytes("UTF-8")

      for {
        uploadResult <- service.upload("download-test.txt", testData, None)
        _ = assert(uploadResult.isRight)
        fileId = uploadResult.toOption.get.id
        downloadResult <- service.download(fileId)
        _ = assert(downloadResult.isDefined)
        downloadedData = downloadResult.get
        _ = assertEquals(downloadedData.toSeq, testData.toSeq)
      } yield ()
    }
  }

  test("download returns None for non-existent file") {
    withTestDb { service =>
      for {
        result <- service.download(UUID.randomUUID().toString)
        _ = assert(result.isEmpty)
      } yield ()
    }
  }

  test("download preserves multi-chunk file integrity") {
    withTestDb { service =>
      // Create data spanning multiple chunks
      val dataSize = FileConstants.ChunkSize * 3 + 1000 // 3 full + partial
      val testData = new Array[Byte](dataSize)
      scala.util.Random.nextBytes(testData)

      for {
        uploadResult <- service.upload("integrity-test.bin", testData, None)
        _ = assert(uploadResult.isRight)
        file = uploadResult.toOption.get
        _ = assertEquals(file.chunkCount, 4)
        downloadResult <- service.download(file.id)
        _ = assert(downloadResult.isDefined)
        _ = assertEquals(downloadResult.get.toSeq, testData.toSeq)
      } yield ()
    }
  }

  test("getProgress returns correct info") {
    withTestDb { service =>
      val testData = new Array[Byte](FileConstants.ChunkSize * 2)
      scala.util.Random.nextBytes(testData)

      for {
        uploadResult <- service.upload("progress-test.bin", testData, None)
        _ = assert(uploadResult.isRight)
        file = uploadResult.toOption.get
        progress <- service.getProgress(file.id)
        _ = assert(progress.isDefined)
        p = progress.get
        _ = assertEquals(p.totalChunks, 2)
        _ = assertEquals(p.downloadedChunks, 2L)
        _ = assert(p.complete)
      } yield ()
    }
  }

  test("getProgress returns None for non-existent file") {
    withTestDb { service =>
      for {
        progress <- service.getProgress(UUID.randomUUID().toString)
        _ = assert(progress.isEmpty)
      } yield ()
    }
  }

  test("listFiles returns uploaded files") {
    withTestDb { service =>
      for {
        _ <- service.upload("file1.txt", "content1".getBytes, None)
        _ <- service.upload("file2.txt", "content2".getBytes, None)
        files <- service.listFiles()
        _ = assertEquals(files.length, 2)
        _ = assert(files.map(_.name).contains("file1.txt"))
        _ = assert(files.map(_.name).contains("file2.txt"))
      } yield ()
    }
  }

  test("deleteFile removes file and chunks") {
    withTestDb { service =>
      for {
        uploadResult <- service.upload("delete-test.txt", "to be deleted".getBytes, None)
        _ = assert(uploadResult.isRight)
        fileId = uploadResult.toOption.get.id
        deleted <- service.deleteFile(fileId)
        _ = assert(deleted)
        afterDelete <- service.getFile(fileId)
        _ = assert(afterDelete.isEmpty)
      } yield ()
    }
  }

  test("hash computation is deterministic") {
    withTestDb { service =>
      val testData = "same content".getBytes("UTF-8")

      for {
        result1 <- service.upload("hash1.txt", testData, None)
        result2 <- service.upload("hash2.txt", testData, None)
        _ = assert(result1.isRight && result2.isRight)
        hash1 = result1.toOption.get.hash
        hash2 = result2.toOption.get.hash
        _ = assertEquals(hash1, hash2)
      } yield ()
    }
  }
}
