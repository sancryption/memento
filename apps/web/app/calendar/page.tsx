import { CalendarModule } from '@/components/calendar-module';
import { PageHeader } from '@/components/page-primitives';

export default function CalendarPage() {
  return (
    <div className="max-w-3xl">
      <PageHeader kicker="Calendar" title="Timeline" />
      <CalendarModule />
    </div>
  );
}
