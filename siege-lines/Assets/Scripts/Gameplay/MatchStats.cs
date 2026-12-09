using SiegeLines.Core;
using UnityEngine;

namespace SiegeLines.Gameplay
{
    /// <summary>What the player did in one match, for the result screen (and later achievements).</summary>
    public class MatchStats
    {
        public int TroopsSent;
        public int Captured;          // buildings the player took
        public int Lost;              // player buildings taken by someone else
        public int EnemiesDefeated;   // enemy troops killed by the player's troops, towers and garrisons
        public int TroopsLost;
        public int Upgrades;
        public int PeakBuildings;

        readonly Match match;
        readonly int me;

        public MatchStats(Match match, int player = Owners.Player)
        {
            this.match = match;
            me = player;
            PeakBuildings = match.BuildingCount(me);
            match.Captured += OnCaptured;
            match.SquadArrived += OnArrived;
            match.TowerFired += OnTowerFired;
            match.Clashed += OnClashed;
            match.Upgraded += b => { if (b.Owner == me) Upgrades++; };
            match.SquadSpawned += s => { if (s.Owner == me) TroopsSent += s.Count; };
        }

        void OnCaptured(Building b, int old)
        {
            if (b.Owner == me) Captured++;
            if (old == me) Lost++;
            PeakBuildings = Mathf.Max(PeakBuildings, match.BuildingCount(me));
        }

        void OnArrived(Building b, Squad s)
        {
            if (b.Owner == s.Owner) return;
            int defenders = Mathf.Min(b.TroopCount, Mathf.CeilToInt(s.Count / Mathf.Max(0.01f, b.Defense)));
            if (s.Owner == me)
            {
                if (b.Owner != Owners.Neutral) EnemiesDefeated += defenders;
                TroopsLost += Mathf.Min(s.Count, Mathf.CeilToInt(b.Troops * b.Defense));
            }
            else if (b.Owner == me)
            {
                EnemiesDefeated += Mathf.Min(s.Count, Mathf.CeilToInt(b.Troops * b.Defense));
                TroopsLost += defenders;
            }
        }

        void OnTowerFired(Building t, Squad s)
        {
            if (t.Owner == me) EnemiesDefeated++;
            else if (s.Owner == me) TroopsLost++;
        }

        void OnClashed(Vector2 at, int a, int b, int k)
        {
            if (a == me || b == me)
            {
                EnemiesDefeated += k;
                TroopsLost += k;
            }
        }

        public MatchSnapshot.StatsState Save() => new MatchSnapshot.StatsState
        {
            sent = TroopsSent, captured = Captured, lost = Lost, defeated = EnemiesDefeated,
            troopsLost = TroopsLost, upgrades = Upgrades, peak = PeakBuildings,
        };

        public void Load(MatchSnapshot.StatsState s)
        {
            TroopsSent = s.sent; Captured = s.captured; Lost = s.lost; EnemiesDefeated = s.defeated;
            TroopsLost = s.troopsLost; Upgrades = s.upgrades; PeakBuildings = Mathf.Max(PeakBuildings, s.peak);
        }
    }
}
