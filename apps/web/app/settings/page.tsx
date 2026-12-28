import { PageHeader } from '@/components/page-primitives';
import { SettingsView } from '@/components/settings-view';

export default function SettingsPage() {
  return (
    <>
      <PageHeader title="Settings" />
      <SettingsView />
    </>
  );
}
