package com.rxxuzi.charon

import cats.effect.{IO, IOApp, ExitCode}
import com.rxxuzi.charon.core.{Config, MasterKey}
import com.rxxuzi.charon.net.{SamClient, Node}
import com.rxxuzi.charon.storage.{Database, FileRepository, RoomRepository}
import com.rxxuzi.charon.service.FileService
import com.rxxuzi.charon.chat.{RoomManager, Cleaner}
import com.rxxuzi.charon.web.WebServer

import scala.concurrent.duration.*

object Main extends IOApp {

  override def run(args: List[String]): IO[ExitCode] = {
    val config = Config.default

    val program = for {
      // Create data directory
      _ <- IO(config.ensureDataDir())
      _ <- IO.println(s"[Charon] Data directory: ${config.dataDir}")

      // Initialize database (for file storage)
      db = new Database(config)
      _ <- db.initialize()
      _ <- IO.println("[Charon] Database initialized")

      // File repository and service
      fileRepo = new FileRepository(db)
      fileService = new FileService(fileRepo)

      // Room repository and manager (loads existing rooms from DB)
      roomRepo = new RoomRepository(db)
      roomManager <- RoomManager.create(roomRepo)
      _ <- IO.println("[Charon] Room manager initialized")

      // Load or create master key
      masterKey <- MasterKey.getOrCreate
      _ <- IO.println(s"[Charon] Master key loaded (${masterKey.take(8)}...)")

      // Start cleaner in background
      cleaner = Cleaner(roomManager)
      _ <- cleaner.startBackground(5.minutes).compile.drain.start
      _ <- IO.println("[Charon] Cleaner started")

      // Start web server
      _ <- IO.println(s"[Charon] Starting web server on http://${config.webHost}:${config.webPort}")

      // Start server and attempt I2P connection
      exitCode <- {
        WebServer.create(config, roomManager, fileService, masterKey, None).flatMap { webServer =>
          webServer.run.use { server =>
            IO.println(s"[Charon] Web server started at ${server.address}") >>
            attemptI2pConnection(config, db, roomManager, fileService) >>
            IO.println("[Charon] Press Ctrl+C to stop") >>
            IO.never.as(ExitCode.Success)
          }
        }
      }
    } yield exitCode

    program.handleErrorWith { e =>
      IO.println(s"[Charon] Error: ${e.getMessage}").as(ExitCode.Error)
    }
  }

  private def attemptI2pConnection(
    config: Config,
    db: Database,
    roomManager: RoomManager,
    fileService: FileService
  ): IO[Unit] = {
    val samClient = new SamClient(config)

    samClient.connect().use { session =>
      val destination = session.getAddress
      IO.println(s"[Charon] Connected to I2P network") >>
      IO.println(s"[Charon] Your I2P address: ${destination.take(32)}...") >>
      // Restart web server with I2P destination
      // (In a real implementation, we'd update the existing server)
      IO.unit
    }.handleErrorWith { e =>
      IO.println(s"[Charon] I2P not available (${e.getMessage}). Running in local-only mode.")
    }
  }
}
