package com.rxxuzi.charon.storage

import cats.effect.IO
import cats.syntax.all.*
import doobie.*
import doobie.implicits.*
import com.rxxuzi.charon.core.Config

// SQLite database manager
class Database(config: Config) {

  private val xa: Transactor[IO] = Transactor.fromDriverManager[IO](
    driver = "org.sqlite.JDBC",
    url = s"jdbc:sqlite:${config.dbPath}",
    user = "",
    password = "",
    logHandler = None
  )

  /** Initializes all database tables. */
  def initialize(): IO[Unit] = {
    val createTables = for {
      _ <- createPostsTable
      _ <- createFilesTable
      _ <- createPeersTable
      _ <- createChunksTable
      _ <- createRoomsTable
      _ <- createRoomMembersTable
      _ <- migratePostsTable
    } yield ()

    createTables.transact(xa)
  }

  // Add parent_id column if not exists
  private val migratePostsTable: ConnectionIO[Unit] = {
    sql"ALTER TABLE posts ADD COLUMN parent_id TEXT".update.run.attempt.map(_ => ())
  }

  private val createPostsTable: ConnectionIO[Int] = sql"""
    CREATE TABLE IF NOT EXISTS posts (
      id TEXT PRIMARY KEY,
      content TEXT NOT NULL,
      author_hash TEXT NOT NULL,
      created_at INTEGER NOT NULL,
      expires_at INTEGER,
      signature TEXT,
      board TEXT DEFAULT 'general',
      parent_id TEXT
    )
  """.update.run

  private val createFilesTable: ConnectionIO[Int] = sql"""
    CREATE TABLE IF NOT EXISTS files (
      id TEXT PRIMARY KEY,
      name TEXT NOT NULL,
      size INTEGER NOT NULL,
      hash TEXT NOT NULL,
      chunk_count INTEGER NOT NULL,
      uploaded_at INTEGER NOT NULL,
      uploader_hash TEXT
    )
  """.update.run

  private val createPeersTable: ConnectionIO[Int] = sql"""
    CREATE TABLE IF NOT EXISTS peers (
      destination TEXT PRIMARY KEY,
      last_seen INTEGER NOT NULL,
      reputation INTEGER DEFAULT 0
    )
  """.update.run

  private val createChunksTable: ConnectionIO[Int] = sql"""
    CREATE TABLE IF NOT EXISTS chunks (
      hash TEXT PRIMARY KEY,
      file_id TEXT NOT NULL,
      chunk_index INTEGER NOT NULL,
      data BLOB NOT NULL,
      FOREIGN KEY (file_id) REFERENCES files(id)
    )
  """.update.run

  private val createRoomsTable: ConnectionIO[Int] = sql"""
    CREATE TABLE IF NOT EXISTS rooms (
      id TEXT PRIMARY KEY,
      name TEXT,
      owner_id TEXT NOT NULL,
      created_at INTEGER NOT NULL,
      expires_at INTEGER NOT NULL,
      max_participants INTEGER NOT NULL,
      max_messages INTEGER NOT NULL,
      is_public INTEGER NOT NULL,
      invite_token TEXT
    )
  """.update.run

  private val createRoomMembersTable: ConnectionIO[Int] = sql"""
    CREATE TABLE IF NOT EXISTS room_members (
      room_id TEXT NOT NULL,
      visitor_id TEXT NOT NULL,
      joined_at INTEGER NOT NULL,
      PRIMARY KEY (room_id, visitor_id),
      FOREIGN KEY (room_id) REFERENCES rooms(id) ON DELETE CASCADE
    )
  """.update.run

  def transactor: Transactor[IO] = xa
}
