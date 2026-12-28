using System.Windows;
using System.Windows.Controls;
using Memento.App.Models;
using Memento.App.ViewModels;

namespace Memento.App.Views;

public partial class CleanupReviewView : UserControl
{
    public CleanupReviewView()
    {
        InitializeComponent();
        DataContextChanged += (_, e) =>
        {
            if (e.OldValue is CleanupReviewViewModel oldVm)
                oldVm.PropertyChanged -= OnVmPropertyChanged;
            if (e.NewValue is CleanupReviewViewModel newVm)
                newVm.PropertyChanged += OnVmPropertyChanged;
        };
    }

    private void OnVmPropertyChanged(object? sender, System.ComponentModel.PropertyChangedEventArgs e)
    {
        if (e.PropertyName == nameof(CleanupReviewViewModel.IsPermanentDeletePromptOpen)
            && ViewModel?.IsPermanentDeletePromptOpen == true)
        {
            Dispatcher.BeginInvoke(() => CancelPermanentDeleteButton.Focus());
        }
    }

    private CleanupReviewViewModel? ViewModel => DataContext as CleanupReviewViewModel;

    private void OnQueueTab(object sender, RoutedEventArgs e) => ViewModel?.SwitchTab(ReviewSubTab.Queue);
    private void OnTrashTab(object sender, RoutedEventArgs e) => ViewModel?.SwitchTab(ReviewSubTab.Trash);
    private void OnHistoryTab(object sender, RoutedEventArgs e) => ViewModel?.SwitchTab(ReviewSubTab.History);
}
