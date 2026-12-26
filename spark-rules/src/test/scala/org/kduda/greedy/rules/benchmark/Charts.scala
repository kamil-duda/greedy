package org.kduda.greedy.rules.benchmark

import java.util.Locale

/** A named row of numbers in a chart, one for each series; none where a series has no number. */
final case class ChartRow(label: String, values: Seq[Option[Double]])

/** Charts as SVG files that need nothing else, for light and dark pages. The series have the same colours in all. */
object Charts {
  private val Width = 760
  private val Font = "font-family=\"system-ui, -apple-system, 'Segoe UI', Helvetica, Arial, sans-serif\""

  /** Two series at most: the colours of the first two are told apart by everybody. */
  private val Styles =
    """<style>
      |.surface{fill:#ffffff}.ink{fill:#191919}.quiet{fill:#666666}.grid{stroke:#e4e4e4;stroke-width:1}
      |.f0{fill:#257de0}.f1{fill:#f47230}.l0{stroke:#257de0}.l1{stroke:#f47230}
      |.line{fill:none;stroke-width:2;stroke-linejoin:round;stroke-linecap:round}.dot{stroke:#ffffff;stroke-width:2}
      |@media (prefers-color-scheme:dark){
      |.surface{fill:#191919}.ink{fill:#efefef}.quiet{fill:#9c9c9c}.grid{stroke:#3a3a3a}.dot{stroke:#191919}
      |.f0{fill:#338ced}.f1{fill:#e76624}.l0{stroke:#338ced}.l1{stroke:#e76624}}
      |</style>""".stripMargin

  /** Bars side by side for every row, with their number at the end. */
  def bars(title: String, unit: String, series: Seq[String], rows: Seq[ChartRow]): String = {
    val left = 170
    val right = 90
    val thick = 14
    val gap = 2
    val band = series.size * (thick + gap) + 16
    val top = 84
    val bottom = top + rows.size * band
    val most = rows.flatMap(_.values.flatten).maxOption.getOrElse(1.0)
    val ticks = steps(most)
    def x(value: Double) = left + value / ticks.last * (Width - left - right)
    val grid = ticks.map { tick =>
      line(x(tick), top - 6, x(tick), bottom.toDouble) + text(x(tick), bottom + 18, number(tick), "quiet", "middle")
    }
    val marks = rows.zipWithIndex.map { case (row, index) =>
      val start = top + index * band + 8
      val name = text(left - 10, start + (band - 16) / 2.0 + 4, row.label, "ink", "end")
      name + row.values.zipWithIndex.map { case (value, of) =>
        val y = start + of * (thick + gap)
        val said = value.fold("no number")(number)
        val bar = value.fold("")(v =>
          endRounded(x(0), y, x(v) - x(0), thick, s"f$of", s"${row.label}, ${series(of)}: $said $unit")
        )
        bar + text(x(value.getOrElse(0)) + 6, y + thick - 3, said, "quiet", "start")
      }.mkString
    }
    svg(title, unit, series, bottom + 34, grid.mkString + marks.mkString)
  }

  /** A line for each series over the rows, whose labels stand below; `logarithmic` when each is ten times the last. */
  def lines(
      title: String,
      unit: String,
      series: Seq[String],
      rows: Seq[ChartRow],
      below: String,
      logarithmic: Boolean
  ): String = {
    val left = 70
    val right = 90
    val top = 84
    val bottom = 320
    val values = rows.flatMap(_.values.flatten).filter(_ > 0)
    val most = values.maxOption.getOrElse(1.0)
    val ticks = if (logarithmic) decades(values.minOption.getOrElse(1), most) else steps(most)
    def x(index: Int) =
      if (rows.size == 1) (left + Width - right) / 2.0
      else left + 20 + index * (Width - left - right - 40.0) / (rows.size - 1)
    def y(value: Double) = {
      def place(v: Double) = if (logarithmic) math.log10(v) else v
      bottom - (place(value) - place(ticks.head)) / (place(ticks.last) - place(ticks.head)) * (bottom - top)
    }
    val grid = ticks.map { tick =>
      line(left, y(tick), Width - right, y(tick)) + text(left - 8, y(tick) + 4, number(tick), "quiet", "end")
    }
    val every = math.max(1, math.ceil(rows.size / 12.0).toInt)
    val names = rows.zipWithIndex.collect {
      case (row, index) if index % every == 0 => text(x(index), bottom + 20, row.label, "quiet", "middle")
    }
    val ends = scala.collection.mutable.ArrayBuffer.empty[Double]
    val marks = series.indices.map { of =>
      val points = rows.zipWithIndex.flatMap { case (row, index) =>
        row.values(of).map(v => (x(index), y(v), row.label, v))
      }
      val path = points.map { case (px, py, _, _) => s"${short(px)},${short(py)}" }.mkString(" ")
      val dots = points.map { case (px, py, label, v) =>
        s"""<circle class="dot f$of" cx="${short(px)}" cy="${short(py)}" r="5"><title>${escaped(label)}, ${escaped(
            series(of)
          )}: ${number(v)} $unit</title></circle>"""
      }
      // the last number, unless another stands there
      val last = points.lastOption.filter { case (_, py, _, _) => ends.forall(end => math.abs(end - py) >= 14) }
      last.foreach(ends += _._2)
      val said = last.fold("") { case (px, py, _, v) => text(px + 12, py + 4, number(v), "ink", "start") }
      s"""<polyline class="line l$of" points="$path"/>""" + dots.mkString + said
    }
    val axis = text((left + Width - right) / 2.0, bottom + 44, below, "quiet", "middle")
    svg(title, unit, series, bottom + 58, grid.mkString + names.mkString + axis + marks.mkString)
  }

  private def svg(title: String, unit: String, series: Seq[String], height: Int, content: String): String = {
    val legend =
      if (series.size < 2) ""
      else
        series.zipWithIndex.map { case (name, of) =>
          val x = 24 + of * 110
          s"""<rect class="f$of" x="$x" y="50" width="12" height="12" rx="3"/>""" + text(
            x + 18,
            60,
            name,
            "ink",
            "start"
          )
        }.mkString
    val heading = s"""<text class="ink" x="24" y="30" font-size="16" font-weight="600">${escaped(title)}</text>""" +
      text(Width - 24, 30, unit, "quiet", "end")
    s"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 $Width $height" width="$Width" height="$height" role="img" $Font font-size="13">
       |<title>${escaped(title)}</title>
       |$Styles
       |<rect class="surface" width="$Width" height="$height" rx="8"/>
       |$heading$legend
       |$content
       |</svg>
       |""".stripMargin
  }

  /** Straight where it begins, round where it ends. */
  private def endRounded(x: Double, y: Int, width: Double, height: Int, style: String, said: String): String = {
    val round = math.min(4, width / 2)
    val straight = short(width - round)
    val r = short(round)
    s"""<path class="$style" d="M${short(x)} ${y}h${straight}a$r $r 0 0 1 $r ${r}v${short(
        height - 2 * round
      )}a$r $r 0 0 1 -$r ${r}h-${straight}z"><title>${escaped(said)}</title></path>"""
  }

  private def line(x1: Double, y1: Double, x2: Double, y2: Double) =
    s"""<line class="grid" x1="${short(x1)}" y1="${short(y1)}" x2="${short(x2)}" y2="${short(y2)}"/>"""

  private def text(x: Double, y: Double, words: String, style: String, anchor: String) =
    s"""<text class="$style" x="${short(x)}" y="${short(y)}" text-anchor="$anchor">${escaped(words)}</text>"""

  private def escaped(words: String) = words.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

  private def short(place: Double) = String.format(Locale.ROOT, "%.1f", Double.box(place)).stripSuffix(".0")

  /** From 10 on without a decimal, thousands apart. */
  def number(value: Double): String =
    if (value == 0) "0"
    else String.format(Locale.ROOT, if (value.abs >= 9.95) "%,.0f" else "%.1f", Double.box(value)).stripSuffix(".0")

  /** From 0 past `most` in a few round steps. */
  private[benchmark] def steps(most: Double): Seq[Double] = {
    val rough = most / 4
    val power = math.pow(10, math.floor(math.log10(rough)))
    val step = Seq(1, 2, 5, 10).map(_ * power).find(_ >= rough).getOrElse(rough)
    (0 to math.ceil(most / step).toInt).map(_ * step)
  }

  /** The powers of ten around all values. */
  private[benchmark] def decades(least: Double, most: Double): Seq[Double] = {
    val first = math.floor(math.log10(least)).toInt
    (first to math.max(first + 1, math.ceil(math.log10(most)).toInt)).map(math.pow(10, _))
  }
}
