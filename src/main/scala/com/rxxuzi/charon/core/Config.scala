package com.rxxuzi.charon.core

import java.nio.file.{Files, Path, Paths}

// Charon configuration
case class Config(
  // SAM API
  samHost: String = "127.0.0.1",
  samPort: Int = 7656,

  // Local web server
  webHost: String = "127.0.0.1",
  webPort: Int = 8080,

  // Storage
  dataDir: Path = Paths.get(System.getProperty("user.home"), ".charon"),
  dbName: String = "charon.db",

  // Network
  sessionName: String = "charon",
  inboundLength: Int = 3,
  outboundLength: Int = 3
) {
  def dbPath: Path = dataDir.resolve(dbName)

  def ensureDataDir(): Unit = {
    if (!Files.exists(dataDir)) {
      Files.createDirectories(dataDir)
    }
  }
}

object Config {
  val default: Config = Config()
}
