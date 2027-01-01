package org.kduda.greedy.rules.benchmark

import java.nio.file.Files
import java.nio.file.Paths

/** Makes `docs/benchmarks/engine.md` and its charts from the numbers of [[EngineBenchmark]] (`make benchmark-report`):
  * the series `before`, and `after` once it is there. The series between them, one for each of the [[Steps]], go into
  * charts and tables of `docs/benchmarks/optimizations.md`, whose text is written by hand.
  */
object BenchmarkReport {

  /** The changes that made the engine faster, in their order: the labels of their series. */
  val Steps: Seq[String] =
    Seq("rows-with-values", "numbered-nodes", "rows-that-move-on", "released-rounds", "preparation", "smaller-parts")

  private val Optimizations = "optimizations.md"

  def main(args: Array[String]): Unit = {
    val directory = Paths.get(sys.props.getOrElse("greedy.repo.root", "."), "docs", "benchmarks")
    def series(labels: Seq[String]) =
      labels.map(label => directory.resolve(s"engine/$label.json")).filter(Files.exists(_)).map(Measured.read)
    val ends = series(Seq("before", "after"))
    val steps = series(Steps)
    val ofSteps =
      if (steps.isEmpty) Map.empty
      else renderSteps(ends.head, steps.map(s => s.label -> s), Files.readString(directory.resolve(Optimizations)))
    (render(ends) ++ ofSteps).foreach { case (name, content) =>
      Files.writeString(directory.resolve(name), content)
      println(s"docs/benchmarks/$name")
    }
  }

  /** The files of the report, by their place in `docs/benchmarks`.
    *
    * @throws IllegalArgumentException
    *   when the series cannot be compared: another machine or data, or other rules
    */
  def render(series: Seq[Measured]): Map[String, String] = {
    require(series.nonEmpty, "nothing has been measured")
    series.drop(1).foreach(comparable(series.head, _))
    val report = new Report(series)
    report.charts.map { case (name, svg) => s"engine/$name.svg" -> svg } + ("engine.md" -> report.page)
  }

  /** The charts of the steps, and `page` with their numbers between its marks, by their place in `docs/benchmarks`.
    *
    * @param before
    *   the engine before all steps
    * @param steps
    *   the engine after each step, by the step's label
    * @param page
    *   has `<!-- numbers of LABEL -->` and `<!-- end of numbers -->` for each step and for `the largest case`
    * @throws IllegalArgumentException
    *   when the series cannot be compared, or `page` has no place for a step
    */
  def renderSteps(before: Measured, steps: Seq[(String, Measured)], page: String): Map[String, String] = {
    steps.foreach { case (_, step) => comparable(before, step) }
    val all = ("before" -> before) +: steps
    val each = all.zip(steps).map { case ((_, without), (label, step)) =>
      val cases = without.cases.filter(one => step.cases.exists(_.name == one.name))
      label -> new Report(Seq(without.copy(label = "without it", cases = cases), step.copy(label = "with it")))
    }
    val charts = each.flatMap { case (label, report) => report.stepCharts(label, before) }
    val tables = each.map { case (label, report) => label -> report.stepNumbers } :+ ("the largest case" -> course(all))
    val written = tables.foldLeft(page) { case (text, (of, table)) => filled(text, of, table) }
    (charts ++ courseCharts(all)).toMap + (Optimizations -> written)
  }

  /** `page` with `table` between the marks of `of`. */
  private def filled(page: String, of: String, table: String): String = {
    val start = s"<!-- numbers of $of -->\n"
    val end = "<!-- end of numbers -->"
    val from = page.indexOf(start) + start.length
    require(from >= start.length && page.indexOf(end, from) >= 0, s"$Optimizations has no place for the numbers of $of")
    page.take(from) + "\n" + table.trim + "\n\n" + page.drop(page.indexOf(end, from))
  }

  /** The largest case that every series has a time of, as it went from step to step. */
  private def largest(all: Seq[(String, Measured)]): Seq[(String, CaseMeasured)] = {
    val names = all.head._2.cases.filter(_.group == "rows").map(_.name)
    names.reverseIterator
      .map(name => all.flatMap { case (label, one) => one.cases.find(c => c.name == name).map(label -> _) })
      .find(found => found.size == all.size && found.forall(_._2.problem.isEmpty))
      .getOrElse(Nil)
  }

  private def courseCharts(all: Seq[(String, Measured)]): Seq[(String, String)] = {
    val runs = largest(all)
    def chart(title: String, unit: String, value: Value) =
      Charts.bars(title, unit, Seq(title), runs.map { case (label, one) => ChartRow(label, Seq(value(one))) })
    Seq(
      "engine/steps-time.svg" -> chart("Time to find the rules, step by step", "seconds", seconds),
      "engine/steps-memory.svg" -> chart("Most kept from round to round, step by step", "MB", kept)
    )
  }

  private def course(all: Seq[(String, Measured)]): String = {
    val what = Seq[(String, Value)](
      "seconds" -> seconds,
      "processor time, s" -> (one => Some(one.cpuSeconds.driver + one.cpuSeconds.executor)),
      "kept, MB" -> kept,
      "working memory of a task, MB" -> (one => Some(one.taskMemory / MB)),
      "between stages, MB" -> shuffled,
      "to disk, MB" -> spilled,
      "Spark jobs" -> (one => Some(one.rounds.map(_.jobs).sum.toDouble))
    )
    table(
      "After" +: what.map(_._1),
      largest(all).map { case (label, one) =>
        label +: what.map { case (_, value) => value(one).fold("–")(Charts.number) }
      }
    )
  }

  private def comparable(one: Measured, other: Measured): Unit = {
    require(
      sameMachine(one.machine, other.machine),
      s"${one.label} was measured on ${one.machine}, ${other.label} on ${other.machine}"
    )
    for (a <- one.cases; b <- other.cases.find(_.name == a.name)) {
      require(a.dataHash == b.dataHash, s"${a.name}: ${one.label} and ${other.label} have other data")
      val same = a.problem.nonEmpty || b.problem.nonEmpty || a.rulesHash == b.rulesHash
      require(same, s"${a.name}: ${one.label} and ${other.label} found other rules")
    }
  }

  /** The virtual machine of Docker has a few kilobytes more or less after each of its starts. */
  private def sameMachine(one: Map[String, String], other: Map[String, String]): Boolean = {
    def memory(of: Map[String, String]) = of.get("memory").fold(0.0)(_.toDouble)
    one - "memory" == other - "memory" && math.abs(memory(one) - memory(other)) < MB
  }

  private val MB = 1e6

  /** A number of a case, if it has one. */
  private type Value = CaseMeasured => Option[Double]

  private val seconds: Value = one => Option.when(one.problem.isEmpty)(one.median)
  private val executorHeap: Value = _.most(_.heap.executor / MB)
  private val driverHeap: Value = _.most(_.heap.driver / MB)
  private val kept: Value = _.most(_.checkpoints / MB)
  private val spilled: Value = one => Option.when(one.rounds.nonEmpty)(one.spilled / MB)
  private val shuffled: Value = one => Option.when(one.rounds.nonEmpty)(one.shuffled / MB)

  /** Numbers stand to the right. */
  private def table(header: Seq[String], rows: Seq[Seq[String]]): String = {
    val sides = "|---|" + "---:|" * (header.size - 1)
    (header.mkString("| ", " | ", " |") +: sides +: rows.map(_.mkString("| ", " | ", " |"))).mkString("", "\n", "\n")
  }

  private final class Report(series: Seq[Measured]) {
    private val labels = series.map(_.label)

    /** The cases of a group in their order, each with what every series has of it. */
    private def group(name: String): Seq[(String, Seq[Option[CaseMeasured]])] = {
      val names = series.flatMap(_.cases.filter(_.group == name).map(_.name)).distinct
      names.map(one => shown(one) -> series.map(_.cases.find(_.name == one)))
    }

    /** With commas between the thousands. */
    private def shown(name: String): String = {
      val (number, rest) = name.span(_.isDigit)
      if (number.isEmpty) name else Charts.number(number.toDouble) + rest
    }

    private def rows(of: String, value: Value, label: String => String = identity): Seq[ChartRow] =
      group(of).map { case (name, found) => ChartRow(label(name), found.map(_.flatMap(value))) }

    private def firstWord(name: String) = name.takeWhile(_ != ' ')

    /** The run of which every round is shown: the largest that ended in all series. */
    private val large: Option[(String, Seq[CaseMeasured])] =
      group("rows").collect {
        case (name, found) if found.forall(_.exists(_.rounds.nonEmpty)) => name -> found.flatten
      }.lastOption

    private def perRound(value: RoundMeasured => Double): Seq[ChartRow] = {
      val runs = large.fold(Seq.empty[CaseMeasured])(_._2)
      val most = runs.map(_.rounds.size).maxOption.getOrElse(0)
      (0 until most).map(round => ChartRow(s"${round + 1}", runs.map(_.rounds.lift(round).map(value))))
    }

    private val rounds = Seq(
      ("rounds-executor", "Executor: memory in use after each round", (r: RoundMeasured) => r.heap.executor / MB),
      ("rounds-driver", "Connect server: memory in use after each round", (r: RoundMeasured) => r.heap.driver / MB),
      ("rounds-kept", "Kept from round to round, in memory and on disk", (r: RoundMeasured) => r.checkpoints / MB)
    )

    val charts: Map[String, String] = {
      def lines(title: String, unit: String, of: String, value: Value, logarithmic: Boolean) =
        Charts.lines(title, unit, labels, rows(of, value, firstWord), of, logarithmic)
      Map(
        "files-time" -> Charts.bars("Time to find the rules", "seconds", labels, rows("files", seconds)),
        "files-memory" -> Charts
          .bars("Executor: most memory in use after a round", "MB", labels, rows("files", executorHeap)),
        "rows-time" -> lines("Time as the rows grow", "seconds", "rows", seconds, logarithmic = true),
        "rows-memory" -> lines(
          "Kept from round to round as the rows grow, in memory and on disk",
          "MB",
          "rows",
          kept,
          logarithmic = false
        ),
        "columns-time" -> lines("Time as the columns grow", "seconds", "columns", seconds, logarithmic = false),
        "columns-memory" -> lines(
          "Kept from round to round as the columns grow, in memory and on disk",
          "MB",
          "columns",
          kept,
          logarithmic = false
        )
      ) ++ (if (large.isEmpty) Nil
            else
              rounds.map { case (name, title, value) =>
                name -> Charts.lines(title, "MB", labels, perRound(value), "round", logarithmic = false)
              })
    }

    def page: String = {
      val changed = if (series.size < 2) "" else ", and how much of it changed"
      paragraphs(
        "# What the engine costs",
        s"Time and memory of the rule induction on the local Spark services$changed. Written by `make benchmark-report` " +
          "from the numbers in [engine/](engine/), which `make benchmark` measures; not to be edited by hand.",
        series.map(about).mkString("\n"),
        differences,
        "How it is measured: the Connect server starts anew before each case, the case runs once to warm up, then three " +
          "times for the time, of which the one in the middle counts (a case whose first run takes more than two minutes " +
          "is measured by that run). One more run stops after each round to collect the garbage and to see what is still " +
          "in use. A run that takes more than 15 minutes is stopped. The rules are the same in all runs, or there is no " +
          "report.",
        "How to read the memory: *kept* is what Spark holds from round to round, in memory and, where that is full, on " +
          "disk; *to disk* is what the work of a round did not find room for; *in use* is what is left on a process's heap " +
          "after collecting the garbage at the end of a round, at most. All of them follow what the engine needs. The " +
          "peak of the containers, under “What it is made of”, does not: Java keeps memory it has once taken, so the peak " +
          "is near the limits (heaps of 1 GB and 2 GB) even for small files.",
        section(
          "Real files",
          "Nursery has 12,960 rows and 9 columns, Mushroom 8,124 rows and 23. `dt` finds rules for the last column, `is` " +
            "for each; `m` and `log` are the ways to choose conditions.",
          Seq("files-time", "files-memory"),
          "files"
        ),
        section(
          "More rows",
          "Generated tables with 10 columns, rules for the last by `m`. Both scales of the first chart grow by the factor " +
            "of ten.",
          Seq("rows-time", "rows-memory"),
          "rows"
        ),
        section(
          "More columns",
          "Generated tables with 10,000 rows, rules for every column by `m`.",
          Seq("columns-time", "columns-memory"),
          "columns"
        ),
        byRound
      ) + "\n"
    }

    /** One under another with an empty line between them. */
    private def paragraphs(parts: String*): String = parts.map(_.trim).filter(_.nonEmpty).mkString("\n\n")

    private def about(one: Measured): String = {
      val states = one.cases.map(c => s"`${c.commit}`, ${c.date}").distinct
      s"- **${one.label}**: commit ${states.mkString("; ")}"
    }

    /** What Spark was told differently, which is part of what is compared. */
    private def differences: String = {
      val keys = series.flatMap(_.settings.keys).distinct.sorted
      val other = keys.filter(key => series.map(_.settings.get(key)).distinct.size > 1)
      val machine = series.head.machine
      val memory = Charts.number(machine.get("memory").fold(0.0)(_.toDouble) / MB)
      val same = s"Docker has ${machine.getOrElse("processors", "?")} processors and $memory MB of memory.\n"
      if (other.isEmpty) same
      else
        same + "\nSettings of Spark that differ:\n\n" + table(
          "Setting" +: labels,
          other.map(key => s"`$key`" +: series.map(_.settings.getOrElse(key, "not set")))
        )
    }

    private def section(title: String, about: String, names: Seq[String], of: String): String = paragraphs(
      s"## $title",
      about,
      names.map(name => s"![$title: ${name.replace('-', ' ')}](engine/$name.svg)").mkString("\n\n"),
      numbers(of),
      "<details>\n<summary>What it is made of</summary>",
      table(detailNames, group(of).flatMap { case (name, found) => found.zip(labels).flatMap(detail(name)) }),
      "</details>"
    )

    private def numbers(of: String): String = numbers(
      group(of),
      Seq(
        "seconds" -> seconds,
        "kept, MB" -> kept,
        "to disk, MB" -> spilled,
        "executor in use, MB" -> executorHeap,
        "server in use, MB" -> driverHeap
      )
    )

    /** All cases of a step, whatever their group. */
    private val everything: Seq[(String, Seq[Option[CaseMeasured]])] = Seq("files", "rows", "columns").flatMap(group)

    def stepNumbers: String = numbers(
      everything,
      Seq("seconds" -> seconds, "kept, MB" -> kept, "between stages, MB" -> shuffled, "to disk, MB" -> spilled)
    )

    /** What a step changed, with each case in percent of what it took `first`: small and large ones in one chart. */
    def stepCharts(label: String, first: Measured): Seq[(String, String)] = {
      def chart(title: String, value: Value) = {
        val whole = first.cases.map(one => shown(one.name) -> value(one)).toMap
        val rows = everything.map { case (name, found) =>
          ChartRow(name, found.map(_.flatMap(value).flatMap(v => whole.get(name).flatten.map(v / _ * 100))))
        }
        Charts.bars(title, "%", labels, rows)
      }
      Seq(
        s"engine/$label-time.svg" -> chart("Time, in percent of the engine at first", seconds),
        s"engine/$label-memory.svg" -> chart("Most kept from round to round, in percent of the engine at first", kept)
      )
    }

    private def numbers(of: Seq[(String, Seq[Option[CaseMeasured]])], what: Seq[(String, Value)]): String = {
      val header = "Case" +: what.flatMap { case (name, _) =>
        compared(labels.map(label => s"$name, $label"), "change")
      }
      val body = of.map { case (name, found) =>
        name +: what.flatMap { case (_, value) =>
          val values = found.map(_.flatMap(value))
          compared(values.map(_.fold("–")(Charts.number)), change(values))
        }
      }
      val notes = for ((name, found) <- of; (one, label) <- found.zip(labels)) yield one match {
        case Some(measured) => measured.problem.orElse(measured.note).map(said => s"- $name, $label: $said")
        case None           => Some(s"- $name: not measured $label")
      }
      table(header, body) + (if (notes.flatten.isEmpty) "" else notes.flatten.mkString("\n", "\n", "\n"))
    }

    private def compared(values: Seq[String], change: String): Seq[String] =
      if (series.size < 2) values else values :+ change

    private def change(values: Seq[Option[Double]]): String = (values.head, values.last) match {
      case (Some(before), Some(after)) if before > 0 => f"${(after / before - 1) * 100}%+.0f %%"
      case _                                         => "–"
    }

    private val detailNames = Seq(
      "Case",
      "Series",
      "Seconds, least to most",
      "Rounds",
      "Jobs",
      "Tasks",
      "Rules",
      "Processor time, server + executor, s",
      "Collecting garbage, s",
      "Peak of the containers, server + executor, MB",
      "Working memory of a task, MB",
      "Between stages, MB"
    )

    private def detail(name: String)(pair: (Option[CaseMeasured], String)): Option[Seq[String]] =
      pair._1.filter(_.problem.isEmpty).map { one =>
        def both(value: PerProcess) = s"${Charts.number(value.driver)} + ${Charts.number(value.executor)}"
        Seq(
          name,
          pair._2,
          s"${Charts.number(one.seconds.min)} – ${Charts.number(one.seconds.max)}",
          s"${one.rounds.size}",
          Charts.number(one.rounds.map(_.jobs).sum),
          Charts.number(one.rounds.map(_.tasks).sum),
          Charts.number(one.rules.toDouble),
          both(one.cpuSeconds),
          both(one.collecting),
          both(PerProcess(one.peak.driver / MB, one.peak.executor / MB)),
          Charts.number(one.taskMemory / MB),
          Charts.number(one.shuffled / MB)
        )
      }

    private def byRound: String = large.fold("") { case (name, runs) =>
      val images = rounds.map { case (file, title, _) => s"![$title](engine/$file.svg)" }.mkString("\n\n")
      val header = "Round" +: labels.flatMap { label =>
        Seq("seconds", "jobs", "executor, MB", "server, MB", "kept, MB").map(what => s"$what, $label")
      }
      val body = (0 until runs.map(_.rounds.size).max).map { round =>
        s"${round + 1}" +: runs.flatMap { run =>
          val end = run.rounds.lift(round)
          def said(value: Option[Double]) = value.fold("–")(Charts.number)
          Seq(said(run.roundSeconds.lift(round)), said(end.map(_.jobs.toDouble))) ++
            rounds.map { case (_, _, value) => said(end.map(value)) }
        }
      }
      paragraphs(
        "## Round by round",
        s"The run on $name: what is still in use when a round has ended and the garbage is collected.",
        images,
        table(header, body)
      )
    }
  }
}
