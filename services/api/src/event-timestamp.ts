import { z } from 'zod';

// Keep seconds mandatory and accept both compact and colon-separated offsets.
// Preserve the signed value verbatim. Zod 4's ISO datetime grammar differs.
const calendarDate = z.iso.date();
const eventTime = /^T(?:[01]\d|2[0-3]):[0-5]\d:[0-5]\d(?:\.\d+)?(?:Z|[+-]\d{2}:?\d{2})$/;
export const eventTimestamp = z.string().max(40).refine((value) =>
  value.length <= 40 && calendarDate.safeParse(value.slice(0, 10)).success &&
  eventTime.test(value.slice(10)),
);
