using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Security.Principal;
using Memento.Core.Domain;
using Memento.Data;
using Memento.Platform.Windows;

namespace Memento.Agent;

public static class AgentControl
{
    private static readonly string UserSid = WindowsIdentity.GetCurrent().User!.Value;
    private static readonly string ObjectPrefix = @"Global\Memento." + UserSid;
    private static readonly string TaskName = "Memento Detection " + UserSid;
    internal static readonly string DataDirectory = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Memento");

    internal static string AgentExecutable => Path.Combine(AppContext.BaseDirectory, "Memento.Agent.exe");
    internal static FileStream LockCredentials() => new(Path.Combine(DataDirectory, "device.lock"),
        FileMode.OpenOrCreate, FileAccess.ReadWrite, FileShare.None);

    public static DetectionStore OpenStore()
    {
        if (SyntheticSession.Active)
            return new DetectionStore(SyntheticSession.Database, new WindowsLocalProtection());
        Directory.CreateDirectory(DataDirectory);
        return new DetectionStore(Path.Combine(DataDirectory, "detection.db"), new WindowsLocalProtection());
    }

    public static WindowsObservation CreateObserver() => new(DataDirectory, AppContext.BaseDirectory);

    public static Mutex AppInstance() => new(false, ObjectPrefix + ".App");
    internal static Mutex AgentInstance() => new(false, ObjectPrefix + ".Agent");

    public static bool TryAcquire(Mutex mutex)
    {
        try { return mutex.WaitOne(0); }
        catch (AbandonedMutexException) { return true; }
    }

    public static bool IsRunning()
    {
        using var instance = AgentInstance();
        if (!TryAcquire(instance))
            return true;
        instance.ReleaseMutex();
        return false;
    }

    internal static EventWaitHandle StopEvent() => new(false, EventResetMode.AutoReset, ObjectPrefix + ".Stop");

    public static void Start()
    {
        if (!IsRunning())
            using (Process.Start(new ProcessStartInfo(AgentExecutable) { UseShellExecute = false })) { }
    }

    public static void Stop()
    {
        if (EventWaitHandle.TryOpenExisting(ObjectPrefix + ".Stop", out var stop))
            using (stop) stop.Set();
    }

    public static void SetStartAtSignIn(bool enabled)
    {
        // Task Scheduler stores only the executable path and an interactive, least-privilege
        // principal. Registration never supplies credentials or asks for elevation.
        var schedulerType = Type.GetTypeFromProgID("Schedule.Service", throwOnError: true)!;
        dynamic scheduler = Activator.CreateInstance(schedulerType)!;
        try
        {
            scheduler.Connect();
            dynamic folder = scheduler.GetFolder(@"\");
            if (!enabled)
            {
                try { folder.DeleteTask(TaskName, 0); }
                catch (COMException exception) when (exception.HResult == unchecked((int)0x80070002)) { }
                return;
            }

            dynamic task = scheduler.NewTask(0);
            task.RegistrationInfo.Description = "Starts Memento detection in the current Windows user session.";
            task.Principal.UserId = UserSid;
            task.Principal.LogonType = 3; // TASK_LOGON_INTERACTIVE_TOKEN
            task.Principal.RunLevel = 0;
            task.Settings.ExecutionTimeLimit = "PT0S";
            task.Settings.DisallowStartIfOnBatteries = false;
            task.Settings.StopIfGoingOnBatteries = false;
            task.Settings.StartWhenAvailable = true;
            dynamic logon = task.Triggers.Create(9); // TASK_TRIGGER_LOGON
            logon.UserId = UserSid;
            dynamic action = task.Actions.Create(0); // TASK_ACTION_EXEC
            action.Path = AgentExecutable;
            folder.RegisterTaskDefinition(TaskName, task, 6, UserSid, null, 3, null); // CREATE_OR_UPDATE
        }
        finally { Marshal.FinalReleaseComObject(scheduler); }
    }

    internal static IReadOnlyDictionary<string, MediaType> Extensions { get; } =
        new Dictionary<string, MediaType>(StringComparer.OrdinalIgnoreCase)
        {
            [".jpg"] = MediaType.Image,
            [".jpeg"] = MediaType.Image,
            [".png"] = MediaType.Image,
            [".gif"] = MediaType.Image,
            [".webp"] = MediaType.Image,
            [".bmp"] = MediaType.Image,
            [".tif"] = MediaType.Image,
            [".tiff"] = MediaType.Image,
            [".heic"] = MediaType.Image,
            [".mp4"] = MediaType.Video,
            [".mov"] = MediaType.Video,
            [".mkv"] = MediaType.Video,
            [".webm"] = MediaType.Video,
            [".avi"] = MediaType.Video,
            [".m4v"] = MediaType.Video
        };
}
