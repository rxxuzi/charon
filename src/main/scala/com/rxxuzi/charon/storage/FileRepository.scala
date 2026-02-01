package com.rxxuzi.charon.storage

import cats.effect.IO
import doobie.*
import doobie.implicits.*
import com.rxxuzi.charon.model.{FileInfo, Chunk}

/**
 * Repository for file and chunk data persistence.
 *
 * Uses SQLite for storage with Doobie for type-safe queries.
 *
 * @param db Database connection
 */
class FileRepository(db: Database) {

  /** Saves or updates file metadata. */
  def save(file: FileInfo): IO[Unit] = {
    sql"""
      INSERT OR REPLACE INTO files (id, name, size, hash, chunk_count, uploaded_at, uploader_hash)
      VALUES (${file.id}, ${file.name}, ${file.size}, ${file.hash}, ${file.chunkCount}, ${file.uploadedAt}, ${file.uploaderHash})
    """.update.run.transact(db.transactor).void
  }

  /** Saves or updates a chunk. */
  def saveChunk(chunk: Chunk): IO[Unit] = {
    sql"""
      INSERT OR REPLACE INTO chunks (hash, file_id, chunk_index, data)
      VALUES (${chunk.hash}, ${chunk.fileId}, ${chunk.chunkIndex}, ${chunk.data})
    """.update.run.transact(db.transactor).void
  }

  /** Finds a file by ID. */
  def findById(id: String): IO[Option[FileInfo]] = {
    sql"""
      SELECT id, name, size, hash, chunk_count, uploaded_at, uploader_hash
      FROM files WHERE id = $id
    """.query[FileInfo].option.transact(db.transactor)
  }

  /** Gets all chunks for a file, ordered by index. */
  def findChunksByFileId(fileId: String): IO[List[Chunk]] = {
    sql"""
      SELECT hash, file_id, chunk_index, data
      FROM chunks WHERE file_id = $fileId
      ORDER BY chunk_index ASC
    """.query[Chunk].to[List].transact(db.transactor)
  }

  /** Finds a chunk by its hash. */
  def findChunkByHash(hash: String): IO[Option[Chunk]] = {
    sql"""
      SELECT hash, file_id, chunk_index, data
      FROM chunks WHERE hash = $hash
    """.query[Chunk].option.transact(db.transactor)
  }

  /** Lists files ordered by upload time (newest first). */
  def listFiles(limit: Int = 50): IO[List[FileInfo]] = {
    sql"""
      SELECT id, name, size, hash, chunk_count, uploaded_at, uploader_hash
      FROM files
      ORDER BY uploaded_at DESC
      LIMIT $limit
    """.query[FileInfo].to[List].transact(db.transactor)
  }

  /** Deletes a file and all its chunks. */
  def delete(id: String): IO[Boolean] = {
    val deleteOps = for {
      _ <- sql"DELETE FROM chunks WHERE file_id = $id".update.run
      deleted <- sql"DELETE FROM files WHERE id = $id".update.run
    } yield deleted > 0
    deleteOps.transact(db.transactor)
  }

  /** Counts total number of files. */
  def count(): IO[Long] = {
    sql"SELECT COUNT(*) FROM files".query[Long].unique.transact(db.transactor)
  }

  /** Counts chunks for a specific file. */
  def countChunks(fileId: String): IO[Long] = {
    sql"SELECT COUNT(*) FROM chunks WHERE file_id = $fileId".query[Long].unique.transact(db.transactor)
  }
}
