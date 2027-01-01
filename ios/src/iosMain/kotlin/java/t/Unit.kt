package java.time.temporal

import java.time.LocalDate

enum class ChronoUnit { DAYS, WEEKS, MONTHS; fun between(a: LocalDate, b: LocalDate): Long = when (this) { DAYS -> b.toEpochDay() - a.toEpochDay(); WEEKS -> (b.toEpochDay() - a.toEpochDay()) / 7; MONTHS -> { val n = (b.year - a.year) * 12L + b.monthValue - a.monthValue; if (n > 0 && b.dayOfMonth < a.dayOfMonth) n - 1 else if (n < 0 && b.dayOfMonth > a.dayOfMonth) n + 1 else n } } }
