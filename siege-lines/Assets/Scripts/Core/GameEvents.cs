using System;

namespace SiegeLines.Core
{
    /// <summary>
    /// Small static event hub so systems (gameplay, UI, audio, achievements) stay decoupled.
    /// Subscribers must unsubscribe in OnDestroy/OnDisable.
    /// </summary>
    public static class GameEvents
    {
        public static event Action<int, int, int> BuildingCaptured;   // buildingId, oldOwner, newOwner
        public static event Action<int> TroopsSent;                   // owner
        public static event Action<bool> MatchEnded;                  // playerWon
        public static event Action CurrencyChanged;
        public static event Action SettingsChanged;

        public static void RaiseBuildingCaptured(int id, int oldOwner, int newOwner) => BuildingCaptured?.Invoke(id, oldOwner, newOwner);
        public static void RaiseTroopsSent(int owner) => TroopsSent?.Invoke(owner);
        public static void RaiseMatchEnded(bool won) => MatchEnded?.Invoke(won);
        public static void RaiseCurrencyChanged() => CurrencyChanged?.Invoke();
        public static void RaiseSettingsChanged() => SettingsChanged?.Invoke();

        /// <summary>Clears every subscriber. Used by tests and on domain reload.</summary>
        public static void ResetAll()
        {
            BuildingCaptured = null;
            TroopsSent = null;
            MatchEnded = null;
            CurrencyChanged = null;
            SettingsChanged = null;
        }
    }
}
