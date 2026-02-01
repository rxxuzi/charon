package com.rxxuzi.charon.net

import cats.effect.{IO, Ref}
import cats.syntax.all.*
import com.rxxuzi.charon.core.Config
import com.rxxuzi.charon.model.FileInfo
import com.rxxuzi.charon.storage.Database
import doobie.*
import doobie.implicits.*

/**
 * A Charon network node for P2P communication.
 *
 * Handles peer discovery, file announcements, and message routing.
 *
 * @param config Application configuration
 * @param db Database connection
 * @param session I2P SAM session
 * @param peers Connected peer destinations
 */
class Node(
  config: Config,
  db: Database,
  session: SamSession,
  peers: Ref[IO, Set[String]]
) {
  import Message.*

  /** Handles an incoming P2P message and returns an optional response. */
  def handleMessage(msg: Message): IO[Option[Message]] = msg match {
    case FileAnnounce(file) =>
      saveFileInfo(file).as(None)

    case PeerAnnounce(dest) =>
      addPeer(dest).as(None)

    case PeerListRequest() =>
      peers.get.map(ps => Some(PeerListResponse(ps.toList)))

    case Ping(ts) =>
      IO.pure(Some(Pong(ts)))

    case _ =>
      IO.pure(None)
  }

  /** Saves file metadata received from a peer. */
  def saveFileInfo(file: FileInfo): IO[Unit] = {
    sql"""
      INSERT OR REPLACE INTO files (id, name, size, hash, chunk_count, uploaded_at, uploader_hash)
      VALUES (${file.id}, ${file.name}, ${file.size}, ${file.hash}, ${file.chunkCount}, ${file.uploadedAt}, ${file.uploaderHash})
    """.update.run.transact(db.transactor).void
  }

  /** Adds a peer and persists it to the database. */
  def addPeer(dest: String): IO[Unit] = {
    peers.update(_ + dest) >>
    sql"""
      INSERT OR REPLACE INTO peers (destination, last_seen, reputation)
      VALUES ($dest, ${System.currentTimeMillis()}, 0)
    """.update.run.transact(db.transactor).void
  }

  /** Broadcasts a message to all connected peers. */
  def broadcast(msg: Message): IO[Unit] = {
    for {
      currentPeers <- peers.get
      _ <- currentPeers.toList.traverse_ { peerDest =>
        sendTo(peerDest, msg).handleError(_ => ())
      }
    } yield ()
  }

  /** Sends a message to a specific peer. */
  def sendTo(dest: String, msg: Message): IO[Unit] = {
    // TODO: Implement actual peer connection via I2P
    IO.unit
  }

  /** Returns this node's I2P destination address. */
  def address: String = session.destination
}

object Node {
  /** Creates a new Node instance. */
  def create(config: Config, db: Database, session: SamSession): IO[Node] = {
    for {
      peersRef <- Ref.of[IO, Set[String]](Set.empty)
    } yield new Node(config, db, session, peersRef)
  }
}
