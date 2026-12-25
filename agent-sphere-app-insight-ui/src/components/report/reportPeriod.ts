export interface ReportPeriodRange {
  start: string;
  end: string;
}

const REPORT_PERIOD = /^(\d{4})-(\d{2})$/;
const MONTH_LABEL = /^(\d{1,2})月$/;

const pad = (value: number) => String(value).padStart(2, '0');

/** Resolves the consecutive month labels shown by a report into an explicit date range. */
export function resolveCumulativePeriod(
  labels: readonly string[] | undefined,
  period: string | undefined,
): ReportPeriodRange | null {
  const periodMatch = period?.match(REPORT_PERIOD);
  if (!periodMatch || !labels?.length) return null;

  const endYear = Number(periodMatch[1]);
  const endMonth = Number(periodMatch[2]);
  if (endMonth < 1 || endMonth > 12) return null;

  const months = labels.map((label) => {
    const match = label.trim().match(MONTH_LABEL);
    const month = match ? Number(match[1]) : Number.NaN;
    return month >= 1 && month <= 12 ? month : null;
  });
  if (months.some((month) => month === null)) return null;

  const monthIndex = (year: number, month: number) => year * 12 + month - 1;
  const endIndex = monthIndex(endYear, endMonth);
  const startIndex = endIndex - labels.length + 1;
  const matchesSequence = months.every(
    (month, index) => month === ((startIndex + index) % 12) + 1,
  );
  if (!matchesSequence) return null;

  const startYear = Math.floor(startIndex / 12);
  const startMonth = (startIndex % 12) + 1;
  return {
    start: `${String(startYear).padStart(4, '0')}-${pad(startMonth)}`,
    end: `${periodMatch[1]}-${pad(endMonth)}`,
  };
}
