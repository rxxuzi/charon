package com.rxxuzi.charon.web

/**
 * Template helper functions for Twirl views.
 *
 * Provides utility methods for formatting timestamps, file sizes,
 * and other display-related transformations used in HTML templates.
 */
object ViewHelpers {

  /**
   * Formats a timestamp as a human-readable "X ago" string.
   *
   * @param timestamp Unix timestamp in milliseconds
   * @return Formatted string like "just now", "5m ago", "2h ago", "3d ago", or ISO date
   */
  def timeAgo(timestamp: Long): String = {
    val seconds = (System.currentTimeMillis() - timestamp) / 1000
    if (seconds < 60) "just now"
    else if (seconds < 3600) s"${seconds / 60}m ago"
    else if (seconds < 86400) s"${seconds / 3600}h ago"
    else if (seconds < 604800) s"${seconds / 86400}d ago"
    else java.time.Instant.ofEpochMilli(timestamp).toString.take(10)
  }

  /**
   * Formats the remaining time until expiration.
   *
   * @param expiresAt Unix timestamp in milliseconds when the item expires
   * @return Formatted string like "expired", "30s", "5m", "2h", or "3d"
   */
  def timeRemaining(expiresAt: Long): String = {
    val remaining = (expiresAt - System.currentTimeMillis()) / 1000
    if (remaining <= 0) "expired"
    else if (remaining < 60) s"${remaining}s"
    else if (remaining < 3600) s"${remaining / 60}m"
    else if (remaining < 86400) s"${remaining / 3600}h"
    else s"${remaining / 86400}d"
  }

  /**
   * Escapes HTML special characters to prevent XSS attacks.
   *
   * @param text Raw text that may contain HTML special characters
   * @return Escaped text safe for HTML rendering
   */
  def escapeHtml(text: String): String = {
    text
      .replace("&", "&amp;")
      .replace("<", "&lt;")
      .replace(">", "&gt;")
      .replace("\"", "&quot;")
      .replace("'", "&#x27;")
  }

  /**
   * Formats a byte count as a human-readable size string.
   *
   * @param bytes Size in bytes
   * @return Formatted string like "512 B", "1 KB", "5 MB", or "2 GB"
   */
  def formatSize(bytes: Long): String = {
    if (bytes < 1024) s"$bytes B"
    else if (bytes < 1024 * 1024) s"${bytes / 1024} KB"
    else if (bytes < 1024 * 1024 * 1024) s"${bytes / 1024 / 1024} MB"
    else s"${bytes / 1024 / 1024 / 1024} GB"
  }

  /**
   * Returns a short file type indicator based on file extension.
   *
   * @param name Filename with extension
   * @return 3-character type indicator (e.g., "PDF", "IMG", "VID", "COD", "FIL")
   */
  def fileIcon(name: String): String = {
    val ext = name.split('.').lastOption.getOrElse("").toLowerCase
    ext match {
      case "pdf" => "PDF"
      case "zip" | "tar" | "gz" | "7z" | "rar" => "ZIP"
      case "jpg" | "jpeg" | "png" | "gif" | "webp" => "IMG"
      case "mp3" | "wav" | "flac" | "ogg" => "AUD"
      case "mp4" | "mkv" | "avi" | "mov" => "VID"
      case "txt" | "md" => "TXT"
      case "js" | "ts" | "py" | "rs" | "go" | "java" | "scala" => "COD"
      case _ => "FIL"
    }
  }

  /**
   * Truncates a session token for display purposes.
   *
   * @param token Full session token
   * @return First 8 characters of the token
   */
  def shortToken(token: String): String = token.take(8)
}
