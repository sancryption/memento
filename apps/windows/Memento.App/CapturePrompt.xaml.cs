using System.Windows;
using System.Windows.Controls;
using Memento.Agent;

namespace Memento.App;

public partial class CapturePrompt : Window
{
    private readonly Func<string, DateTime?, Task> save;
    internal bool Saved { get; private set; }

    internal CapturePrompt(CaptureTarget target, TimeZoneInfo zone, Func<string, DateTime?, Task> save)
    {
        InitializeComponent();
        this.save = save;
        if (SystemParameters.HighContrast)
        {
            Background = SystemColors.WindowBrush;
            Foreground = Feedback.Foreground = SystemColors.WindowTextBrush;
        }
        FileLabel.Text = target.Name;
        ZoneLabel.Text = zone.DisplayName + (target.Scope == "Local" ? " · Local only" : " · Saves locally, queues sync");
        var initial = TimeZoneInfo.ConvertTime(DateTimeOffset.Now, zone).AddHours(1);
        Day.SelectedDate = initial.Date;
        Day.DateValidationError += (_, _) =>
        {
            Day.SelectedDate = null;
            Feedback.Text = "Enter a valid date.";
        };
        Hour.ItemsSource = Enumerable.Range(0, 24).Select(i => i.ToString("D2"));
        Minute.ItemsSource = Enumerable.Range(0, 60).Select(i => i.ToString("D2"));
        Hour.SelectedIndex = initial.Hour;
        Minute.SelectedIndex = initial.Minute;
        var area = SystemParameters.WorkArea;
        MaxHeight = Math.Max(100, area.Height - 32);
        MaxWidth = area.Width;
        Left = Math.Max(area.Left, area.Right - Width - 16);
        SizeChanged += (_, _) => Top = Math.Max(area.Top, area.Bottom - ActualHeight - 16);
        Closing += (_, e) => e.Cancel = !Options.IsEnabled;
    }

    private async void Choose(object sender, RoutedEventArgs e)
    {
        if (!Options.IsEnabled || e.OriginalSource is not Button { Tag: string key })
            return;
        Feedback.Text = "";
        if (key == "LATER")
        {
            Close();
            return;
        }
        if (key is "CUSTOM" or "CANCEL")
        {
            Choices.Visibility = key == "CUSTOM" ? Visibility.Collapsed : Visibility.Visible;
            CustomPanel.Visibility = key == "CUSTOM" ? Visibility.Visible : Visibility.Collapsed;
            if (key == "CUSTOM") Day.Focus();
            else Choices.Children[6].Focus();
            return;
        }
        DateTime? custom = null;
        if (key == "SAVE")
        {
            if (Day.SelectedDate is not DateTime date || Hour.SelectedIndex < 0 || Minute.SelectedIndex < 0)
            {
                Feedback.Text = "Select a date and time.";
                return;
            }
            custom = date.Date.AddHours(Hour.SelectedIndex).AddMinutes(Minute.SelectedIndex);
            key = "CUSTOM";
        }
        Options.IsEnabled = false;
        Feedback.Text = "Saving…";
        try
        {
            await save(key, custom);
            Saved = true;
        }
        catch (ArgumentException) { Feedback.Text = "Choose a valid time from one minute to 365 days ahead."; }
        catch (InvalidOperationException) { Feedback.Text = "Item or account changed. Reopen from Library to review."; }
        catch (Exception) { Feedback.Text = "Could not verify or save. Check the file and try again."; }
        finally { Options.IsEnabled = true; }
        if (Saved)
            Close();
    }
}
