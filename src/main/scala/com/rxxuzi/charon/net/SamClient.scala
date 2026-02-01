package com.rxxuzi.charon.net

import cats.effect.{IO, Resource}
import cats.effect.std.Queue
import cats.syntax.all.*
import com.rxxuzi.charon.core.Config

import java.io.{BufferedReader, InputStreamReader, PrintWriter}
import java.net.Socket
import scala.util.matching.Regex

// I2P SAM V3 API client
class SamClient(config: Config) {
  import SamClient.*

  // Connect to SAM bridge and perform handshake
  def connect(): Resource[IO, SamSession] = {
    for {
      socket <- Resource.make(
        IO.blocking(new Socket(config.samHost, config.samPort))
      )(s => IO.blocking(s.close()).handleError(_ => ()))

      reader <- Resource.eval(IO.blocking(
        new BufferedReader(new InputStreamReader(socket.getInputStream))
      ))
      writer <- Resource.eval(IO.blocking(
        new PrintWriter(socket.getOutputStream, true)
      ))

      session <- Resource.eval(handshake(reader, writer, config))
    } yield session
  }

  private def handshake(
    reader: BufferedReader,
    writer: PrintWriter,
    config: Config
  ): IO[SamSession] = {
    for {
      // HELLO VERSION
      _ <- send(writer, "HELLO VERSION MIN=3.1 MAX=3.1")
      helloResp <- receive(reader)
      _ <- IO.raiseWhen(!helloResp.contains("RESULT=OK"))(
        SamError(s"HELLO failed: $helloResp")
      )

      // SESSION CREATE
      sessionCmd = s"SESSION CREATE STYLE=STREAM ID=${config.sessionName} DESTINATION=TRANSIENT " +
        s"inbound.length=${config.inboundLength} outbound.length=${config.outboundLength}"
      _ <- send(writer, sessionCmd)
      sessionResp <- receive(reader)

      destination <- IO.fromOption(
        DestinationPattern.findFirstMatchIn(sessionResp).map(_.group(1))
      )(SamError(s"SESSION CREATE failed: $sessionResp"))

    } yield SamSession(
      sessionId = config.sessionName,
      destination = destination,
      reader = reader,
      writer = writer
    )
  }

  private def send(writer: PrintWriter, msg: String): IO[Unit] =
    IO.blocking(writer.println(msg))

  private def receive(reader: BufferedReader): IO[String] =
    IO.blocking(reader.readLine())
}

object SamClient {
  val DestinationPattern: Regex = """DESTINATION=(\S+)""".r

  case class SamError(message: String) extends Exception(message)
}

// SAM session
case class SamSession(
  sessionId: String,
  destination: String,
  reader: BufferedReader,
  writer: PrintWriter
) {
  // Connect to specified I2P destination
  def connect(dest: String): IO[Unit] = {
    for {
      _ <- IO.blocking(writer.println(s"STREAM CONNECT ID=$sessionId DESTINATION=$dest"))
      resp <- IO.blocking(reader.readLine())
      _ <- IO.raiseWhen(!resp.contains("RESULT=OK"))(
        SamClient.SamError(s"STREAM CONNECT failed: $resp")
      )
    } yield ()
  }

  // Accept incoming connection
  def accept(): IO[String] = {
    for {
      _ <- IO.blocking(writer.println(s"STREAM ACCEPT ID=$sessionId"))
      resp <- IO.blocking(reader.readLine())
      peerDest <- IO.fromOption(
        SamClient.DestinationPattern.findFirstMatchIn(resp).map(_.group(1))
      )(SamClient.SamError(s"STREAM ACCEPT failed: $resp"))
    } yield peerDest
  }

  // Send data
  def send(data: String): IO[Unit] =
    IO.blocking(writer.println(data))

  // Receive data
  def receive(): IO[String] =
    IO.blocking(reader.readLine())

  // Get I2P address
  def getAddress: String = destination
}
