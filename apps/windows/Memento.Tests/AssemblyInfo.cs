using Xunit;

// WPF application resources and SQLite pool resets are process-wide test state.
// Keep the complete Windows suite enabled while preventing cross-class interference.
[assembly: CollectionBehavior(DisableTestParallelization = true)]
