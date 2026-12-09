using UnityEngine;

namespace SiegeLines.Core
{
    /// <summary>
    /// Player preferences that survive restarts, stored in the save file (<see cref="SaveSystem"/>).
    /// Every setter raises <see cref="GameEvents.SettingsChanged"/>.
    /// </summary>
    public static class Settings
    {
        static SaveData D => SaveSystem.Data;

        public static Difficulty Difficulty
        {
            get => (Difficulty)Mathf.Clamp(D.difficulty, 0, 2);
            set { D.difficulty = (int)value; Changed(); }
        }

        /// <summary>Index into <see cref="GameConfig.SendFractions"/> (default 50%).</summary>
        public static int SendIndex
        {
            get => Mathf.Clamp(D.sendIndex, 0, GameConfig.SendFractions.Length - 1);
            set { D.sendIndex = Mathf.Clamp(value, 0, GameConfig.SendFractions.Length - 1); Changed(); }
        }

        public static float SendFraction => GameConfig.SendFractions[SendIndex];

        public static bool ShowRange { get => D.showRange; set { D.showRange = value; Changed(); } }
        public static bool TutorialDone { get => D.tutorialDone; set { D.tutorialDone = value; Changed(); } }
        public static bool Sound { get => D.sound; set { D.sound = value; Changed(); } }
        public static bool Music { get => D.music; set { D.music = value; Changed(); } }
        public static bool Vibration { get => D.vibration; set { D.vibration = value; Changed(); } }

        /// <summary>Quick battles started; used to pick the next generated map.</summary>
        public static int Battles { get => D.battles; set { D.battles = value; SaveSystem.MarkDirty(); } }

        static void Changed()
        {
            SaveSystem.MarkDirty();
            GameEvents.RaiseSettingsChanged();
        }

        /// <summary>Back to a fresh install: settings, progress, stats and any saved battle.</summary>
        public static void ResetAll()
        {
            SaveSystem.ResetAll();
            Progress.NotifyReset();
            GameEvents.RaiseSettingsChanged();
        }
    }
}
