using System.Collections.Generic;
using SiegeLines.Core;
using UnityEngine;

namespace SiegeLines.Gameplay
{
    /// <summary>
    /// Seeded skirmish maps for one player against one AI. Layouts are point-symmetric
    /// (every building has a mirror through the centre), so both sides start even.
    /// Every map is checked to be connected within <see cref="GameConfig.LinkRange"/>.
    /// </summary>
    public static class LevelGenerator
    {
        public const float MinSpacing = 1.9f;
        const float EdgeMargin = 0.9f;

        public static LevelData Skirmish(int seed, Difficulty difficulty, int pairs = 5)
        {
            for (int attempt = 0; attempt < 40; attempt++)
            {
                var d = TryBuild(seed * 131 + attempt, difficulty, Mathf.Clamp(pairs, 2, 9));
                if (d != null && IsConnected(d)) { d.seed = seed; return d; }
            }
            var demo = LevelData.Demo(difficulty); // always valid fallback
            demo.seed = seed;
            return demo;
        }

        static LevelData TryBuild(int seed, Difficulty difficulty, int pairs)
        {
            var rng = new System.Random(seed);
            var d = new LevelData { name = "Skirmish " + seed, theme = (EnvironmentTheme)(Mathf.Abs(seed) % 6) };
            var pts = new List<Vector2>();

            float hx = GameConfig.MapHalfWidth - EdgeMargin;
            float hz = GameConfig.MapHalfDepth - EdgeMargin - 0.4f;

            Vector2 hq = new Vector2(R(rng, -1.2f, 1.2f), -hz + R(rng, 0f, 0.5f));
            Add(d, pts, BuildingType.Headquarters, hq, Owners.Player, 2, 20);

            int placed = 0, guard = 0;
            while (placed < pairs && guard++ < 400)
            {
                // only the bottom half; the mirror goes on top
                var p = new Vector2(R(rng, -hx, hx), R(rng, -hz, -0.5f));
                if (!Free(pts, p) || !Free(pts, -p) || (p - (-p)).magnitude < MinSpacing) continue;
                BuildingType type = PickType(rng);
                int troops = type == BuildingType.Tower ? rng.Next(12, 19) : type == BuildingType.Factory ? rng.Next(9, 15) : rng.Next(4, 12);
                Add(d, pts, type, p, Owners.Neutral, Owners.Neutral, troops);
                placed++;
            }
            if (placed < Mathf.Min(pairs, 3)) return null;

            // a single tower exactly in the centre is its own mirror, so it keeps the map fair
            if (rng.NextDouble() < 0.5 && Free(pts, Vector2.zero))
            {
                d.buildings.Add(new BuildingSpec(BuildingType.Tower, 0f, 0f, Owners.Neutral, 16));
                pts.Add(Vector2.zero);
            }

            d.ai.Add(new AiSpec(2, difficulty));
            return d;
        }

        static BuildingType PickType(System.Random rng)
        {
            double r = rng.NextDouble();
            if (r < 0.55) return BuildingType.Barracks;
            if (r < 0.82) return BuildingType.Factory;
            return BuildingType.Tower;
        }

        /// <summary>Adds a building and its mirror through the map centre.</summary>
        static void Add(LevelData d, List<Vector2> pts, BuildingType type, Vector2 p, int owner, int mirrorOwner, int troops)
        {
            d.buildings.Add(new BuildingSpec(type, Round(p.x), Round(p.y), owner, troops));
            d.buildings.Add(new BuildingSpec(type, Round(-p.x), Round(-p.y), mirrorOwner, troops));
            pts.Add(p); pts.Add(-p);
        }

        static bool Free(List<Vector2> pts, Vector2 p)
        {
            foreach (var q in pts) if ((q - p).sqrMagnitude < MinSpacing * MinSpacing) return false;
            return true;
        }

        static float R(System.Random rng, float a, float b) => a + (float)rng.NextDouble() * (b - a);
        static float Round(float v) => Mathf.Round(v * 100f) / 100f;

        /// <summary>True when every building can reach every other through chains of links.</summary>
        public static bool IsConnected(LevelData d)
        {
            int n = d.buildings.Count;
            if (n == 0) return false;
            var seen = new bool[n];
            var stack = new Stack<int>();
            stack.Push(0); seen[0] = true;
            int count = 1;
            float r2 = GameConfig.LinkRange * GameConfig.LinkRange;
            while (stack.Count > 0)
            {
                int i = stack.Pop();
                var a = new Vector2(d.buildings[i].x, d.buildings[i].z);
                for (int j = 0; j < n; j++)
                {
                    if (seen[j]) continue;
                    var b = new Vector2(d.buildings[j].x, d.buildings[j].z);
                    if ((a - b).sqrMagnitude <= r2) { seen[j] = true; count++; stack.Push(j); }
                }
            }
            return count == n;
        }
    }
}
