import Link from 'next/link';

export default function HomePage() {
  return (
    <main className="mx-auto flex min-h-screen max-w-3xl flex-col justify-center px-6 py-16">
      <p className="text-xs font-semibold uppercase tracking-widest text-slate-400">
        Phase 1 Engineering Foundation
      </p>
      <h1 className="mt-3 text-3xl font-semibold tracking-tight text-white">Memento</h1>
      <p className="mt-4 text-sm leading-6 text-slate-300">
        This web application is the synchronized metadata control plane for Memento. It does not
        monitor local filesystems directly, store local-only media bytes, or delete files
        automatically upon expiration.
      </p>
      <div className="mt-8 flex flex-wrap gap-3 text-sm">
        <Link
          href="/dashboard"
          className="rounded-md border border-slate-700 bg-slate-900 px-4 py-2 text-slate-100 hover:bg-slate-800"
        >
          Dashboard shell
        </Link>
        <Link
          href="/devices"
          className="rounded-md border border-slate-800 px-4 py-2 text-slate-300 hover:border-slate-700"
        >
          Devices shell
        </Link>
        <Link
          href="/cleanup"
          className="rounded-md border border-slate-800 px-4 py-2 text-slate-300 hover:border-slate-700"
        >
          Cleanup review shell
        </Link>
      </div>
    </main>
  );
}
