namespace Memento.Data;

// One initial lifetime per stable media ID. Observation versions are independent of lifecycle versions.
public sealed class CaptureDecision
{
    public Guid Id { get; set; }
    public long ReadyAt { get; set; }
    public bool Presented { get; set; }
    public string? Scope { get; set; }
    public string Status { get; set; } = "Pending";
    public Guid? EventId { get; set; }
    public long? DecidedAt { get; set; }
    public long? ExpiresAt { get; set; }
    public string? Zone { get; set; }
    public int ObservationVersion { get; set; }
    public string? Sequence { get; set; }
}
