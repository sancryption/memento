using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using Memento.App.ViewModels;

namespace Memento.App.Controls;

public partial class AccountDrawer : UserControl
{
    public AccountDrawer()
    {
        InitializeComponent();
    }

    private MainViewModel? ViewModel => DataContext as MainViewModel;

    private void OnBackdropClick(object sender, MouseButtonEventArgs e) => ViewModel?.CloseAccountDrawer();
    private void OnPanelClick(object sender, MouseButtonEventArgs e) => e.Handled = true;
    private void OnClose(object sender, RoutedEventArgs e) => ViewModel?.CloseAccountDrawer();

    private async void OnSignIn(object sender, RoutedEventArgs e)
    {
        if (ViewModel is not { } vm) return;
        var password = PasswordInput.Password;
        PasswordInput.Clear();
        await vm.ConnectAndSignInAsync(password);
    }

    private async void OnRegister(object sender, RoutedEventArgs e)
    {
        if (ViewModel is not { } vm) return;
        var password = PasswordInput.Password;
        PasswordInput.Clear();
        await vm.RegisterAccountAsync(password);
    }

    private void OnPreviewKeyDown(object sender, KeyEventArgs e)
    {
        if (e.Key == Key.Escape)
        {
            e.Handled = true;
            ViewModel?.CloseAccountDrawer();
        }
    }
}
