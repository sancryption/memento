using System.Windows;
using System.Windows.Controls;
using Memento.App.Models;
using Memento.App.ViewModels;

namespace Memento.App.Views;

public partial class TimelineView : UserControl
{
    public TimelineView()
    {
        InitializeComponent();
    }

    private TimelineViewModel? ViewModel => DataContext as TimelineViewModel;

    private void OnCalendarMode(object sender, RoutedEventArgs e) => ViewModel?.SwitchMode(true);
    private void OnTimelineMode(object sender, RoutedEventArgs e) => ViewModel?.SwitchMode(false);

    private void OnCalendarDayClick(object sender, RoutedEventArgs e)
    {
        if (sender is FrameworkElement { Tag: CalendarDayCell cell } && ViewModel is { } vm)
            vm.SelectDay(cell);
    }
}
