export function ShellNotice({ title, description }: { title: string; description: string }) {
  return (
    <main className="mx-auto max-w-3xl px-6 py-16">
      <p className="text-xs font-semibold uppercase tracking-widest text-slate-400">
        Route Shell — Phase 1
      </p>
      <h1 className="mt-2 text-2xl font-semibold text-white">{title}</h1>
      <p className="mt-3 text-sm leading-6 text-slate-300">{description}</p>
      <p className="mt-6 rounded-md border border-slate-800 bg-slate-900/60 p-4 text-xs text-slate-400">
        Not yet connected to backend data. No local media, sync states, or cleanup results are
        simulated.
      </p>
    </main>
  );
}
