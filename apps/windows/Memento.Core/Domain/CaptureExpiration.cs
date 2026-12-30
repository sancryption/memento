namespace Memento.Core.Domain;

public static class CaptureExpiration
{
    public static DateTimeOffset? Resolve(string choice, DateTimeOffset now, TimeZoneInfo zone, DateTime? custom = null)
    {
        var today = TimeZoneInfo.ConvertTime(now, zone).Date;
        DateTimeOffset? result = choice switch
        {
            "1_HOUR" => now.AddHours(1),
            "3_HOURS" => now.AddHours(3),
            "7_DAYS" => now.AddDays(7),
            "30_DAYS" => now.AddDays(30),
            "TONIGHT" => Local(today.AddDays(1).AddSeconds(-1)),
            "TOMORROW" => Local(today.AddDays(2).AddSeconds(-1)),
            "CUSTOM" when custom.HasValue => Local(custom.Value),
            "KEEP_FOREVER" => null,
            _ => throw new ArgumentException("Choose a valid date and time.")
        };
        if (result <= now || result > now.AddDays(365) || (choice == "CUSTOM" && result < now.AddMinutes(1)))
            throw new ArgumentException("Choose a future time within 365 days.");
        return result?.ToUniversalTime();

        DateTimeOffset Local(DateTime value) => ResolveLocal(value, zone);
    }

    public static DateTimeOffset ResolveLocal(DateTime value, TimeZoneInfo zone)
    {
        var wall = DateTime.SpecifyKind(value, DateTimeKind.Unspecified);
        if (zone.IsInvalidTime(wall))
            throw new ArgumentException("This time does not exist. Choose another time.");
        var offset = zone.IsAmbiguousTime(wall) ? zone.GetAmbiguousTimeOffsets(wall).Max() : zone.GetUtcOffset(wall);
        return new DateTimeOffset(wall, offset);
    }
}
