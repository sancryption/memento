using Memento.Core.Domain;
using Xunit;

namespace Memento.Tests;

public sealed class LifecycleContractTests
{
    [Fact]
    public void LifecycleState_ContainsExpectedCoreStates()
    {
        Assert.True(Enum.IsDefined(LifecycleState.Detected));
        Assert.True(Enum.IsDefined(LifecycleState.AwaitingUserReview));
        Assert.True(Enum.IsDefined(LifecycleState.AwaitingPlatformApproval));
        Assert.True(Enum.IsDefined(LifecycleState.Trashed));
        Assert.True(Enum.IsDefined(LifecycleState.PermanentlyDeleted));
        Assert.True(Enum.IsDefined(LifecycleState.DeviceRevoked));
    }
}
