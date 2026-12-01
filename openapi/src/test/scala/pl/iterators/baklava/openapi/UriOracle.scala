package pl.iterators.baklava.openapi

import pl.iterators.baklava.{CollectionStyle, PathStyle}

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

object UriOracle {

  def percentDecode(raw: String, plusIsSpace: Boolean): String = {
    val bytes = new ByteArrayOutputStream()
    var i     = 0
    while (i < raw.length) {
      raw.charAt(i) match {
        case '%' =>
          require(i + 3 <= raw.length, s"truncated escape in '$raw'")
          bytes.write(Integer.parseInt(raw.substring(i + 1, i + 3), 16))
          i += 3
        case '+' if plusIsSpace =>
          bytes.write(' '.toInt)
          i += 1
        case _ =>
          val end = if (Character.isHighSurrogate(raw.charAt(i)) && i + 1 < raw.length) i + 2 else i + 1
          bytes.write(raw.substring(i, end).getBytes(StandardCharsets.UTF_8))
          i = end
      }
    }
    new String(bytes.toByteArray, StandardCharsets.UTF_8)
  }

  def rawQuery(url: String): String = {
    val beforeFragment = url.takeWhile(_ != '#')
    beforeFragment.indexOf('?') match {
      case -1  => ""
      case idx => beforeFragment.substring(idx + 1)
    }
  }

  def rawPath(url: String): String = {
    val beforeQuery = url.takeWhile(c => c != '?' && c != '#')
    val schemeEnd   = beforeQuery.indexOf("://")
    if (schemeEnd < 0) beforeQuery
    else
      beforeQuery.indexOf('/', schemeEnd + 3) match {
        case -1  => ""
        case idx => beforeQuery.substring(idx)
      }
  }

  private def rawPairs(url: String): Seq[(String, String)] =
    rawQuery(url).split("&", -1).toSeq.filter(_.nonEmpty).map { pair =>
      pair.indexOf('=') match {
        case -1  => percentDecode(pair, plusIsSpace = true)                   -> ""
        case idx => percentDecode(pair.substring(0, idx), plusIsSpace = true) -> pair.substring(idx + 1)
      }
    }

  private val wireDelimiter: Map[CollectionStyle, String] = Map(
    CollectionStyle.CommaSeparated -> ",",
    CollectionStyle.PipeDelimited  -> "\\||%7[cC]",
    CollectionStyle.SpaceDelimited -> "%20|\\+"
  )

  def queryValues(url: String, name: String, style: CollectionStyle): Seq[String] = {
    val raw = rawPairs(url).collect { case (`name`, value) => value }
    wireDelimiter.get(style) match {
      case None            => raw.map(percentDecode(_, plusIsSpace = true))
      case Some(delimiter) =>
        require(raw.size <= 1, s"$style parameter '$name' appears ${raw.size} times in $url")
        raw.flatMap(_.split(delimiter, -1).toSeq).map(percentDecode(_, plusIsSpace = true))
    }
  }

  def pathValues(segment: String, name: String, style: PathStyle, collection: Boolean): Seq[String] = {
    def strip(prefix: String): String = {
      require(segment.startsWith(prefix), s"segment '$segment' does not start with '$prefix' for $style")
      segment.substring(prefix.length)
    }
    def split(raw: String, delimiter: String): Seq[String] =
      if (collection) raw.split(java.util.regex.Pattern.quote(delimiter), -1).toSeq else Seq(raw)
    val raw = style match {
      case PathStyle.Simple         => split(segment, ",")
      case PathStyle.Label          => split(strip("."), ",")
      case PathStyle.LabelExploded  => split(strip("."), ".")
      case PathStyle.Matrix         => split(strip(s";$name="), ",")
      case PathStyle.MatrixExploded =>
        if (!collection) Seq(strip(s";$name="))
        else
          split(strip(";"), ";").map { item =>
            require(item.startsWith(s"$name="), s"matrix item '$item' does not start with '$name=' in '$segment'")
            item.substring(name.length + 1)
          }
    }
    raw.map(percentDecode(_, plusIsSpace = false))
  }
}
