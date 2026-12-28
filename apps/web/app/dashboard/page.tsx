import { LibraryMetadataView } from '@/components/library-view';
import { PageHeader } from '@/components/page-primitives';

export default function DashboardPage() {
  return (
    <>
      <PageHeader kicker="Metadata only" title="Library" />
      <LibraryMetadataView />
    </>
  );
}
