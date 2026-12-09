using System;
using System.Collections.Generic;
using SiegeLines.AI;
using SiegeLines.Core;
using UnityEngine;

namespace SiegeLines.Gameplay
{
    /// <summary>
    /// The 100-level campaign. Levels 1–5 are hand-made (Resources/Levels/level_NNN.json) and teach
    /// one idea each; the rest are generated from the level number along a difficulty curve: more
    /// neutrals, more towers, stronger and more numerous enemies, six themed worlds. Every level is
    /// deterministic, and its par time (second star) comes from simulating a strong AI playing it.
    /// </summary>
    public static class Campaign
    {
        public const int Count = GameConfig.CampaignLevelCount;
        public const int HandMade = 5;
        public const int LevelsPerWorld = 17;

        public static readonly string[] WorldNames = { "Green Vale", "Sunscorch Dunes", "Frostpeak", "Deepwood", "Iron Works", "Ember Rift" };

        public static int WorldOf(int level) => Mathf.Clamp((level - 1) / LevelsPerWorld, 0, WorldNames.Length - 1);
        public static EnvironmentTheme ThemeOf(int level) => (EnvironmentTheme)WorldOf(level);

        static readonly Dictionary<int, LevelData> cache = new Dictionary<int, LevelData>();

        /// <summary>Bump whenever generation or the hand-made levels change, so a stale bake is ignored.</summary>
        public const int GeneratorVersion = 2; // 2: AI sort changed (allocation fix), which changes which layouts pass the fairness check
        public const string BakedResource = "Levels/campaign_baked";

        [Serializable]
        public class Baked
        {
            public int generatorVersion;
            public List<LevelData> levels = new List<LevelData>();
        }

        static Baked baked;
        static bool bakedTried;
        public static bool UsingBaked { get; private set; }

        /// <summary>
        /// Levels come pre-built from the bake (Resources/Levels/campaign_baked.json, written at build time),
        /// so opening a level never waits on the fairness simulations. Without a valid bake they're built live.
        /// </summary>
        static LevelData FromBake(int n)
        {
            if (!bakedTried)
            {
                bakedTried = true;
                var ta = Resources.Load<TextAsset>(BakedResource);
                if (ta != null)
                {
                    var b = JsonUtility.FromJson<Baked>(ta.text);
                    if (b != null && b.generatorVersion == GeneratorVersion && b.levels.Count == Count) baked = b;
                    else Debug.LogWarning("[SiegeLines] Campaign bake is out of date; building levels live.");
                }
            }
            UsingBaked = baked != null;
            return baked != null ? baked.levels[n - 1].Clone() : null;
        }

        /// <summary>A fresh copy of campaign level <paramref name="n"/> (1-based), par time included.</summary>
        public static LevelData Level(int n)
        {
            n = Mathf.Clamp(n, 1, Count);
            if (!cache.TryGetValue(n, out var d))
            {
                d = FromBake(n) ?? Build(n);
                cache[n] = d;
            }
            return d.Clone();
        }

        /// <summary>Builds level <paramref name="n"/> from scratch (the baker and tests use this; the game uses <see cref="Level"/>).</summary>
        public static LevelData Build(int n)
        {
            {
                LevelData d = n <= HandMade ? LoadHandMade(n) : Generate(n);
                if (d == null) d = Generate(n);
                d.campaign = n;
                d.theme = ThemeOf(n);
                if (string.IsNullOrEmpty(d.name) || n > HandMade) d.name = $"Level {n}";
                else d.name = $"Level {n} · {d.name}";
                if (string.IsNullOrEmpty(d.subtitle)) d.subtitle = WorldNames[WorldOf(n)];
                if (d.par <= 0f) d.par = ComputePar(d);
                return d;
            }
        }

        /// <summary>All 100 levels as the bake file's JSON.</summary>
        public static string BakeJson()
        {
            var b = new Baked { generatorVersion = GeneratorVersion };
            for (int n = 1; n <= Count; n++) b.levels.Add(Build(n));
            return JsonUtility.ToJson(b);
        }

        /// <summary>Forgets cached and baked levels (tests).</summary>
        public static void ClearCache() { cache.Clear(); baked = null; bakedTried = false; }

        static LevelData LoadHandMade(int n)
        {
            var ta = Resources.Load<TextAsset>($"Levels/level_{n:000}");
            if (ta == null) { Debug.LogError($"[SiegeLines] Missing Levels/level_{n:000}.json"); return null; }
            var d = JsonUtility.FromJson<LevelData>(ta.text);
            return d;
        }

        // ───────────────────────────── generation ─────────────────────────────

        public static int EnemiesFor(int n) => n < 25 ? 1 : n < 60 ? (n % 3 == 0 ? 2 : 1) : (n % 4 == 0 ? 3 : 2);

        public static Difficulty DifficultyFor(int n) => n <= 15 ? Difficulty.Easy : n <= 50 ? Difficulty.Medium : Difficulty.Hard;

        /// <summary>Highest head start the balancer will give the player.</summary>
        public const int MaxBonus = 4;

        /// <summary>Battles should fit a short session: the reference player must win within this.</summary>
        public const float MaxReferenceSeconds = 300f;

        /// <summary>
        /// Builds a map for level <paramref name="n"/> and proves it fair: a Hard AI playing your side must
        /// win it. Candidate layouts that fail are thrown away; after several failures the player gets a
        /// bigger head start (bonus 1: HQ as strong as the enemy's; 2+: more troops; 3+: an outpost).
        /// Par comes from the winning reference run.
        /// </summary>
        public static LevelData Generate(int n, int seedOverride = 0)
        {
            int seed = seedOverride != 0 ? seedOverride : n * 7919 + 17;
            LevelData last = null;
            int attempt = 0;
            for (int bonus = 0; bonus <= MaxBonus; bonus++)
                for (int tries = 0; tries < 6; tries++, attempt++)
                {
                    var d = TryGenerate(n, seed + attempt * 104729, bonus);
                    if (d == null || !LevelGenerator.IsConnected(d)) continue;
                    d.seed = seed + attempt;
                    last = d;
                    float t = SimulateReference(d, out bool won);
                    if (!won || t > MaxReferenceSeconds) continue; // unfair, or too long for a phone session
                    d.par = Mathf.Max(ParMinimum, Mathf.Ceil(t * 1.3f / 15f) * 15f);
                    return d;
                }
            if (last != null) { Debug.LogWarning($"[SiegeLines] Level {n}: no layout passed the fairness check"); return last; }
            Debug.LogWarning($"[SiegeLines] Level {n}: generator fell back to a skirmish map");
            return LevelGenerator.Skirmish(seed, DifficultyFor(n));
        }

        static LevelData TryGenerate(int n, int seed, int bonus)
        {
            var rng = new System.Random(seed);
            float R(float a, float b) => a + (float)rng.NextDouble() * (b - a);
            var d = new LevelData();
            var pts = new List<Vector2>();
            bool Free(Vector2 p) { foreach (var q in pts) if ((q - p).sqrMagnitude < LevelGenerator.MinSpacing * LevelGenerator.MinSpacing) return false; return true; }
            void Add(BuildingType t, Vector2 p, int owner, int troops, int level = 1)
            {
                d.buildings.Add(new BuildingSpec(t, Mathf.Round(p.x * 100f) / 100f, Mathf.Round(p.y * 100f) / 100f, owner, troops, level));
                pts.Add(p);
            }

            float progress = (n - 1) / (float)(Count - 1);            // 0 .. 1 across the campaign
            int enemies = EnemiesFor(n);
            var diff = DifficultyFor(n);
            int hqLevel = n > 80 ? 3 : n > 40 ? 2 : 1;

            // player: bottom centre, a little stronger early on
            int playerTroops = Mathf.RoundToInt(Mathf.Lerp(26f, 20f, progress)) + (bonus >= 2 ? (bonus - 1) * 8 : 0);
            int playerHqLevel = bonus >= 1 ? hqLevel : 1;
            var playerHqPos = new Vector2(R(-1.2f, 1.2f), R(-6.6f, -6.1f));
            Add(BuildingType.Headquarters, playerHqPos, Owners.Player, playerTroops, playerHqLevel);
            if (bonus >= 3)
                for (int tries = 0; tries < 30; tries++)
                {
                    var p = playerHqPos + new Vector2(R(-2.6f, 2.6f), R(1.6f, 2.8f));
                    if (Mathf.Abs(p.x) > 4f || !Free(p)) continue;
                    Add(BuildingType.Barracks, p, Owners.Player, 10);
                    break;
                }

            // enemies along the top
            Vector2[] slots = enemies == 1 ? new[] { new Vector2(R(-1.4f, 1.4f), R(6.1f, 6.6f)) }
                            : enemies == 2 ? new[] { new Vector2(R(-3.3f, -2.4f), R(5.6f, 6.4f)), new Vector2(R(2.4f, 3.3f), R(5.6f, 6.4f)) }
                            : new[] { new Vector2(R(-3.4f, -2.8f), R(5.0f, 5.8f)), new Vector2(R(-0.6f, 0.6f), R(6.3f, 6.8f)), new Vector2(R(2.8f, 3.4f), R(5.0f, 5.8f)) };
            int enemyTroops = Mathf.RoundToInt(Mathf.Lerp(10f, 26f, progress)) - (enemies - 1) * 3;
            for (int i = 0; i < enemies; i++)
            {
                Add(BuildingType.Headquarters, slots[i], 2 + i, enemyTroops, hqLevel);
                d.ai.Add(new AiSpec(2 + i, diff));
            }
            // later levels: each enemy also starts with an outpost
            if (n > 30)
                for (int i = 0; i < enemies; i++)
                {
                    var hq = slots[i];
                    for (int tries = 0; tries < 30; tries++)
                    {
                        var p = hq + new Vector2(R(-2.4f, 2.4f), R(-3.0f, -1.6f));
                        if (Mathf.Abs(p.x) > 4f || !Free(p)) continue;
                        Add(BuildingType.Barracks, p, 2 + i, Mathf.RoundToInt(enemyTroops * 0.4f));
                        break;
                    }
                }

            // neutrals: two near the player first (so every level has a fair opening), then the rest anywhere
            int neutrals = Mathf.Clamp(5 + n / 10, 5, 13);
            float towerChance = Mathf.Lerp(0.08f, 0.28f, progress);
            float factoryChance = 0.28f;
            int placed = 0, guard = 0;
            var playerHq = pts[0];
            while (placed < neutrals && guard++ < 2000)
            {
                Vector2 p = placed < 2
                    ? playerHq + new Vector2(R(-3.2f, 3.2f), R(1.8f, 4.0f))
                    : new Vector2(R(-4f, 4f), R(-6.8f, 6.8f));
                if (Mathf.Abs(p.x) > 4f || Mathf.Abs(p.y) > 6.9f || !Free(p)) continue;
                double r = rng.NextDouble();
                var type = placed < 2 ? BuildingType.Barracks : r < towerChance ? BuildingType.Tower : r < towerChance + factoryChance ? BuildingType.Factory : BuildingType.Barracks;
                int baseTroops = type == BuildingType.Tower ? 10 : type == BuildingType.Factory ? 8 : 4;
                int troops = baseTroops + rng.Next(0, 3 + n / 12);
                if (placed < 2) troops = 3 + rng.Next(0, 4);
                Add(type, p, Owners.Neutral, troops);
                placed++;
            }
            if (placed < neutrals - 1) return null;
            return d;
        }

        // ───────────────────────────── stars ─────────────────────────────

        public const float ParMinimum = 60f;

        /// <summary>
        /// Par = how long a strong AI playing your side needs, plus 30% slack, rounded up to 15 s.
        /// Returns <see cref="ParWhenUnbeaten"/> if the reference AI can't win (the level test catches that).
        /// </summary>
        public const float ParWhenUnbeaten = 600f;

        public static float ComputePar(LevelData level)
        {
            float t = SimulateReference(level, out bool won);
            if (!won) return ParWhenUnbeaten;
            float par = Mathf.Ceil(t * 1.3f / 15f) * 15f;
            return Mathf.Max(ParMinimum, par);
        }

        /// <summary>Plays the level with a Hard AI on the player's side. Returns elapsed seconds.</summary>
        public static float SimulateReference(LevelData level, out bool playerWon, float limitSeconds = 900f)
        {
            var m = new Match(level.Clone());
            var ais = new List<AiController> { new AiController(m, Owners.Player, Difficulty.Hard, level.seed + 99) };
            foreach (var a in level.ai) ais.Add(new AiController(m, a.owner, a.difficulty, level.seed + a.owner));
            int steps = Mathf.CeilToInt(limitSeconds / Match.Step);
            for (int i = 0; i < steps && !m.Ended; i++)
            {
                foreach (var ai in ais) ai.Tick(Match.Step);
                m.Tick(Match.Step);
            }
            playerWon = m.PlayerWon;
            return m.Elapsed;
        }

        /// <summary>1 star for winning, 2 for beating par, 3 for beating par without losing a building.</summary>
        public static int Stars(bool won, float seconds, float par, int buildingsLost)
        {
            if (!won) return 0;
            int s = 1;
            if (par <= 0f || seconds <= par) s++;
            if (s == 2 && buildingsLost == 0) s++;
            return s;
        }

        public static string[] StarGoals(LevelData level)
        {
            int p = Mathf.RoundToInt(level.par);
            return new[] { "Win the battle", $"Win within {p / 60}:{p % 60:00}", "…without losing a building" };
        }

        // ───────────────────────────── daily challenge ─────────────────────────────

        public static int DayKey(DateTime date) => date.Year * 10000 + date.Month * 100 + date.Day;

        static readonly Dictionary<int, LevelData> dailyCache = new Dictionary<int, LevelData>();
        static System.Threading.Tasks.Task dailyWarmup;

        /// <summary>Builds today's challenge on a worker thread while the player is on the menu.</summary>
        public static System.Threading.Tasks.Task PrewarmDaily(DateTime date)
        {
            int key = DayKey(date);
            lock (dailyCache) if (dailyCache.ContainsKey(key)) return System.Threading.Tasks.Task.CompletedTask;
            if (dailyWarmup != null && !dailyWarmup.IsCompleted) return dailyWarmup;
            dailyWarmup = System.Threading.Tasks.Task.Run(() => Daily(date));
            return dailyWarmup;
        }

        public static bool DailyReady(DateTime date) { lock (dailyCache) return dailyCache.ContainsKey(DayKey(date)); }

        /// <summary>One shared challenge per calendar day: two enemies, medium-hard, seeded by the date.</summary>
        public static LevelData Daily(DateTime date)
        {
            int key = DayKey(date);
            lock (dailyCache) if (dailyCache.TryGetValue(key, out var hit)) return hit.Clone();
            var built = BuildDaily(date, key);
            lock (dailyCache) dailyCache[key] = built;
            return built.Clone();
        }

        static LevelData BuildDaily(DateTime date, int key)
        {
            int pseudoLevel = 40 + key % 41;                              // a mid-to-late campaign feel
            var d = Generate(pseudoLevel, key);
            d.campaign = -1;
            d.theme = (EnvironmentTheme)(key % 6);
            d.name = "Daily challenge";
            d.subtitle = date.ToString("d MMMM yyyy");
            for (int i = 0; i < d.ai.Count; i++) d.ai[i] = new AiSpec(d.ai[i].owner, Difficulty.Medium);
            d.par = ComputePar(d);
            return d;
        }

        public static void ClearDailyCache() { lock (dailyCache) dailyCache.Clear(); }
    }
}
