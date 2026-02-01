package com.rxxuzi.charon.chat

import cats.effect.IO
import fs2.Stream
import scala.concurrent.duration.*

/**
 * Automatic cleanup service for expired rooms and messages.
 *
 * Runs periodically to remove data that has exceeded its TTL.
 *
 * @param roomManager The room manager to clean
 */
case class Cleaner(roomManager: RoomManager) {

  /**
   * Runs a single cleanup pass.
   * @return Total number of items removed (rooms + messages)
   */
  def cleanOnce: IO[Int] = {
    for {
      rooms <- roomManager.cleanExpired
      messages <- roomManager.cleanExpiredMessages
    } yield rooms + messages
  }

  /**
   * Creates a stream that runs cleanup at regular intervals.
   * @param interval Time between cleanup runs
   * @return Stream emitting cleanup counts
   */
  def startBackground(interval: FiniteDuration = 5.minutes): Stream[IO, Int] = {
    Stream
      .awakeEvery[IO](interval)
      .evalMap(_ => cleanOnce)
  }

  /**
   * Runs the cleanup loop forever (blocking).
   * @param interval Time between cleanup runs
   */
  def run(interval: FiniteDuration = 5.minutes): IO[Nothing] =
    startBackground(interval).compile.drain.foreverM
}
