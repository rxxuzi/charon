package com.rxxuzi.charon.storage

import cats.effect.IO
import cats.implicits.*
import munit.CatsEffectSuite
import com.rxxuzi.charon.model.{FileInfo, Chunk}
import com.rxxuzi.charon.core.Config

import java.nio.file.{Files, Path}
import java.util.UUID

class FileRepositorySpec extends CatsEffectSuite {

  private def withTestDb[A](f: FileRepository => IO[A]): IO[A] = {
    val tempDir = Files.createTempDirectory("charon-repo-test")
    val config = Config.default.copy(dataDir = tempDir)
    val db = new Database(config)

    for {
      _ <- db.initialize()
      fileRepo = new FileRepository(db)
      result <- f(fileRepo)
      _ <- IO(Files.deleteIfExists(config.dbPath))
      _ <- IO(Files.deleteIfExists(tempDir))
    } yield result
  }

  test("save and findById work correctly") {
    withTestDb { repo =>
      val file = FileInfo(
        id = UUID.randomUUID().toString,
        name = "test.txt",
        size = 1024,
        hash = "testhash123",
        chunkCount = 1,
        uploadedAt = System.currentTimeMillis(),
        uploaderHash = Some("user123")
      )

      for {
        _ <- repo.save(file)
        found <- repo.findById(file.id)
        _ = assert(found.isDefined)
        _ = assertEquals(found.get.name, file.name)
        _ = assertEquals(found.get.size, file.size)
        _ = assertEquals(found.get.hash, file.hash)
        _ = assertEquals(found.get.uploaderHash, file.uploaderHash)
      } yield ()
    }
  }

  test("findById returns None for non-existent file") {
    withTestDb { repo =>
      for {
        found <- repo.findById(UUID.randomUUID().toString)
        _ = assert(found.isEmpty)
      } yield ()
    }
  }

  test("saveChunk and findChunksByFileId work correctly") {
    withTestDb { repo =>
      val fileId = UUID.randomUUID().toString
      val chunks = List(
        Chunk("hash0", fileId, 0, "chunk0".getBytes),
        Chunk("hash1", fileId, 1, "chunk1".getBytes),
        Chunk("hash2", fileId, 2, "chunk2".getBytes)
      )

      for {
        _ <- chunks.traverse(repo.saveChunk)
        found <- repo.findChunksByFileId(fileId)
        _ = assertEquals(found.length, 3)
        _ = assertEquals(found.map(_.chunkIndex), List(0, 1, 2)) // should be ordered
      } yield ()
    }
  }

  test("findChunkByHash returns correct chunk") {
    withTestDb { repo =>
      val chunk = Chunk("uniquehash", "fileid", 0, "data".getBytes)

      for {
        _ <- repo.saveChunk(chunk)
        found <- repo.findChunkByHash("uniquehash")
        _ = assert(found.isDefined)
        _ = assertEquals(found.get.fileId, chunk.fileId)
      } yield ()
    }
  }

  test("listFiles returns files ordered by upload time") {
    withTestDb { repo =>
      val now = System.currentTimeMillis()
      val files = List(
        FileInfo("id1", "old.txt", 100, "h1", 1, now - 2000, None),
        FileInfo("id2", "new.txt", 100, "h2", 1, now, None),
        FileInfo("id3", "mid.txt", 100, "h3", 1, now - 1000, None)
      )

      for {
        _ <- files.traverse(repo.save)
        listed <- repo.listFiles(10)
        _ = assertEquals(listed.length, 3)
        _ = assertEquals(listed.head.name, "new.txt") // newest first
        _ = assertEquals(listed.last.name, "old.txt") // oldest last
      } yield ()
    }
  }

  test("delete removes file and cascades to chunks") {
    withTestDb { repo =>
      val fileId = UUID.randomUUID().toString
      val file = FileInfo(fileId, "delete.txt", 100, "hash", 2, System.currentTimeMillis(), None)
      val chunks = List(
        Chunk("c1", fileId, 0, "chunk0".getBytes),
        Chunk("c2", fileId, 1, "chunk1".getBytes)
      )

      for {
        _ <- repo.save(file)
        _ <- chunks.traverse(repo.saveChunk)
        deleted <- repo.delete(fileId)
        _ = assert(deleted)
        fileAfter <- repo.findById(fileId)
        _ = assert(fileAfter.isEmpty)
        chunksAfter <- repo.findChunksByFileId(fileId)
        _ = assertEquals(chunksAfter.length, 0)
      } yield ()
    }
  }

  test("count returns correct number of files") {
    withTestDb { repo =>
      for {
        initial <- repo.count()
        _ = assertEquals(initial, 0L)
        _ <- repo.save(FileInfo("id1", "a.txt", 100, "h", 1, System.currentTimeMillis(), None))
        _ <- repo.save(FileInfo("id2", "b.txt", 100, "h", 1, System.currentTimeMillis(), None))
        count <- repo.count()
        _ = assertEquals(count, 2L)
      } yield ()
    }
  }

  test("countChunks returns correct number") {
    withTestDb { repo =>
      val fileId = UUID.randomUUID().toString

      for {
        _ <- repo.saveChunk(Chunk("c1", fileId, 0, "data".getBytes))
        _ <- repo.saveChunk(Chunk("c2", fileId, 1, "data".getBytes))
        _ <- repo.saveChunk(Chunk("c3", "other-file", 0, "data".getBytes))
        count <- repo.countChunks(fileId)
        _ = assertEquals(count, 2L)
      } yield ()
    }
  }

  test("save with same id replaces existing file") {
    withTestDb { repo =>
      val fileId = UUID.randomUUID().toString
      val original = FileInfo(fileId, "original.txt", 100, "h1", 1, System.currentTimeMillis(), None)
      val updated = FileInfo(fileId, "updated.txt", 200, "h2", 2, System.currentTimeMillis(), None)

      for {
        _ <- repo.save(original)
        _ <- repo.save(updated)
        found <- repo.findById(fileId)
        _ = assert(found.isDefined)
        _ = assertEquals(found.get.name, "updated.txt")
        _ = assertEquals(found.get.size, 200L)
      } yield ()
    }
  }
}
