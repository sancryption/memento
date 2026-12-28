import Link from 'next/link';
import { EmptyMetadataModule, PageHeader } from '@/components/page-primitives';

export function ShellNotice({
  title,
  description,
  kicker = 'Metadata control plane',
  statusTitle = 'Not connected',
  statusNote = 'Not yet connected to backend data. No local media, sync states, or cleanup results are simulated.',
  backHref = '/settings',
  backLabel = 'Back to Settings',
}: {
  title: string;
  description: string;
  kicker?: string;
  statusTitle?: string;
  statusNote?: string;
  backHref?: string;
  backLabel?: string;
}) {
  return (
    <div className="max-w-2xl">
      <PageHeader kicker={kicker} title={title} subtitle={description} />
      <EmptyMetadataModule
        title={statusTitle}
        description={statusNote}
        action={
          <Link href={backHref} className="m-btn m-btn-quiet">
            {backLabel}
          </Link>
        }
      />
    </div>
  );
}
