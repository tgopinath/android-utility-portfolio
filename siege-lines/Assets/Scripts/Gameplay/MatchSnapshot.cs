using System;
using System.Collections.Generic;

namespace SiegeLines.Gameplay
{
    /// <summary>
    /// A battle frozen mid-play, so it survives the app being closed: the level, the clock, every
    /// building, every marching squad, every half-sent order, and the player's stats so far.
    /// JSON-serialisable with JsonUtility.
    /// </summary>
    [Serializable]
    public class MatchSnapshot
    {
        public const int Format = 1;
        public int format = Format;
        public LevelData level;
        public float elapsed;
        public int nextSquadId;
        public List<BuildingState> buildings = new List<BuildingState>();
        public List<SquadState> squads = new List<SquadState>();
        public List<OrderState> orders = new List<OrderState>();
        public StatsState stats = new StatsState();
        public bool tutorial;
        public long savedAtUnix;

        [Serializable] public struct BuildingState { public int owner, level; public float troops, fireCooldown; }
        [Serializable] public struct SquadState { public int id, owner, count, from, to; public float travelled, lane; }
        [Serializable] public struct OrderState { public int owner, from, to, remaining, emitted; public float timer; }
        [Serializable] public struct StatsState { public int sent, captured, lost, defeated, troopsLost, upgrades, peak; }

        /// <summary>One-line description for the "resume?" prompt.</summary>
        public string Describe()
        {
            int s = (int)elapsed;
            return $"{level?.name}  ·  {s / 60}:{s % 60:00} in";
        }
    }
}
