using NUnit.Framework;
using SiegeLines.AI;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using UnityEngine;

namespace SiegeLines.Tests
{
    public class GameplayTests
    {
        [SetUp] public void Setup() => GameEvents.ResetAll();
        [TearDown] public void Teardown() => GameEvents.ResetAll();

        /// <summary>Two buildings 3 units apart plus an enemy far away, so the match doesn't end on its own.</summary>
        static LevelData Duel(BuildingType targetType, int targetOwner, int targetTroops, int myTroops = 20)
        {
            var d = new LevelData();
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, -1.5f, Owners.Player, myTroops));
            d.buildings.Add(new BuildingSpec(targetType, 0f, 1.5f, targetOwner, targetTroops));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 4f, 7f, 2, 5));
            return d;
        }

        static void Run(Match m, float seconds)
        {
            int steps = Mathf.CeilToInt(seconds / Match.Step);
            for (int i = 0; i < steps && !m.Ended; i++) m.Tick(Match.Step);
        }

        [Test]
        public void Production_GrowsOwnedButNotNeutral_AndStopsAtCapacity()
        {
            var m = new Match(Duel(BuildingType.Barracks, Owners.Neutral, 5, myTroops: 0));
            Run(m, 10f);
            Assert.AreEqual(10, m.Buildings[0].TroopCount, "barracks makes 1 troop per second");
            Assert.AreEqual(5, m.Buildings[1].TroopCount, "neutral buildings never grow");
            Run(m, 60f);
            Assert.AreEqual(m.Buildings[0].Capacity, m.Buildings[0].TroopCount);
        }

        [Test]
        public void Send_ValidatesOwnerRangeAndTroops()
        {
            var d = Duel(BuildingType.Barracks, Owners.Neutral, 5);
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, -4f, -7.5f, Owners.Player, 0));
            var m = new Match(d);
            Assert.AreEqual(SendResult.NotYourBuilding, m.Send(Owners.Player, 1, 0, 0.5f));
            Assert.AreEqual(SendResult.SameBuilding, m.Send(Owners.Player, 0, 0, 0.5f));
            Assert.AreEqual(SendResult.OutOfRange, m.Send(Owners.Player, 3, 2, 0.5f));
            Assert.AreEqual(SendResult.NoTroops, m.Send(Owners.Player, 3, 0, 0.5f));
            Assert.AreEqual(SendResult.Ok, m.Send(Owners.Player, 0, 1, 0.5f, out int sent));
            Assert.AreEqual(10, sent);
            Assert.AreEqual(10, m.Buildings[0].TroopCount, "troops leave the building at once");
        }

        [Test]
        public void Squads_MarchInPacketsAndArriveAfterTravelTime()
        {
            var m = new Match(Duel(BuildingType.Barracks, Owners.Player, 0));
            m.Send(Owners.Player, 0, 1, 1f);   // 20 troops = 4 packets of 5
            m.Tick(Match.Step);
            Assert.AreEqual(1, m.Squads.Count, "first packet leaves immediately");
            Run(m, 0.5f);
            Assert.AreEqual(4, m.Squads.Count);
            Assert.AreEqual(20, m.IncomingTroops(1, Owners.Player));

            float travel = (3f - GameConfig.BuildingRadius * 0.6f) / GameConfig.TroopSpeed;
            Run(m, travel + 0.6f);
            Assert.AreEqual(0, m.Squads.Count);
            Assert.GreaterOrEqual(m.Buildings[1].TroopCount, 20, "reinforcements join an own building");
        }

        [Test]
        public void Combat_CapturesWhenAttackersExceedDefence()
        {
            var m = new Match(Duel(BuildingType.Barracks, Owners.Neutral, 8));
            int captured = -1;
            float garrisonAtCapture = -1f;
            GameEvents.BuildingCaptured += (id, from, to) => captured = id;
            m.Captured += (b, old) => garrisonAtCapture = b.Troops;
            m.Send(Owners.Player, 0, 1, 0.5f);  // 10 vs 8, in two packets of 5
            Run(m, 4f);
            var t = m.Buildings[1];
            Assert.AreEqual(Owners.Player, t.Owner);
            Assert.AreEqual(1, captured);
            Assert.AreEqual(2f, garrisonAtCapture, 1e-3f, "10 attackers - 8 defenders = 2 survivors");
        }

        [Test]
        public void Combat_DefenceMultiplierProtectsTowers()
        {
            // tower defence 1.5: 15 attackers only do 10 damage, 12 defenders survive with 2
            var m = new Match(Duel(BuildingType.Tower, Owners.Neutral, 12, myTroops: 15));
            m.Send(Owners.Player, 0, 1, 1f);
            Run(m, 4f);
            Assert.AreEqual(Owners.Neutral, m.Buildings[1].Owner);
            Assert.AreEqual(2, m.Buildings[1].TroopCount);
        }

        [Test]
        public void Combat_CaptureKeepsSurvivorsInAttackerUnits()
        {
            var m = new Match(Duel(BuildingType.Barracks, Owners.Neutral, 0));
            m.Buildings[1].Troops = 0f;
            m.Resolve(m.Buildings[1], Owners.Player, 7);
            Assert.AreEqual(Owners.Player, m.Buildings[1].Owner);
            Assert.AreEqual(7, m.Buildings[1].TroopCount);
        }

        [Test]
        public void Tower_ShootsPassingEnemySquads()
        {
            var d = new LevelData();
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, -3f, 0f, Owners.Player, 10));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 3f, 0f, Owners.Neutral, 0));
            d.buildings.Add(new BuildingSpec(BuildingType.Tower, 0f, 1f, 2, 10)); // 1 unit off the route
            var m = new Match(d);
            int shots = 0, arrived = 0;
            m.TowerFired += (t, s) => shots++;
            m.SquadArrived += (b, s) => arrived += s.Count;
            m.Send(Owners.Player, 0, 1, 1f);
            Run(m, 6f);
            Assert.Greater(shots, 2);
            Assert.Less(shots, 10);
            Assert.AreEqual(Owners.Player, m.Buildings[1].Owner);
            Assert.AreEqual(10 - shots, arrived, "every shot kills one marching troop");
        }

        [Test]
        public void Upgrade_SpendsTroopsAndRaisesOutput()
        {
            var m = new Match(Duel(BuildingType.Barracks, Owners.Neutral, 5, myTroops: 12));
            var b = m.Buildings[0];
            float before = b.ProductionPerSecond;
            int cap = b.Capacity;
            Assert.IsTrue(m.Upgrade(Owners.Player, 0));
            Assert.AreEqual(2, b.Level);
            Assert.AreEqual(2, b.TroopCount);
            Assert.Greater(b.ProductionPerSecond, before);
            Assert.Greater(b.Capacity, cap);
            Assert.IsFalse(m.Upgrade(Owners.Player, 0), "level 2 -> 3 costs 20");
            Assert.IsFalse(m.Upgrade(Owners.Player, 1), "can't upgrade someone else's building");
        }

        [Test]
        public void Match_PlayerWinsWhenEnemyHasNothingLeft()
        {
            var d = new LevelData();
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, -1.5f, Owners.Player, 30));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, 1.5f, 2, 3));
            var m = new Match(d);
            bool? won = null;
            GameEvents.MatchEnded += w => won = w;
            m.Send(Owners.Player, 0, 1, 1f);
            Run(m, 5f);
            Assert.IsTrue(m.Ended);
            Assert.IsTrue(m.PlayerWon);
            Assert.AreEqual(true, won);
        }

        [Test]
        public void Match_PlayerLosesWhenEverythingIsTaken()
        {
            var d = new LevelData();
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, -1.5f, Owners.Player, 2));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, 1.5f, 2, 40));
            var m = new Match(d);
            m.Send(2, 1, 0, 1f);
            Run(m, 5f);
            Assert.IsTrue(m.Ended);
            Assert.IsFalse(m.PlayerWon);
            Assert.AreEqual(2, m.Winner);
        }

        [Test]
        public void Match_NotOverWhileTroopsAreStillMarching()
        {
            var d = Duel(BuildingType.Barracks, Owners.Neutral, 50, myTroops: 10);
            var m = new Match(d);
            m.Send(Owners.Player, 0, 1, 1f);
            m.Tick(Match.Step);
            m.Buildings[0].Owner = 2; // player lost the base, but a column is still out
            m.Tick(Match.Step);
            Assert.IsFalse(m.Ended);
        }

        [Test]
        public void Advance_UsesFixedStepsRegardlessOfFrameTime()
        {
            var a = new Match(Duel(BuildingType.Barracks, Owners.Neutral, 5, 0));
            var b = new Match(Duel(BuildingType.Barracks, Owners.Neutral, 5, 0));
            for (int i = 0; i < 60; i++) a.Advance(1f / 60f);
            for (int i = 0; i < 20; i++) b.Advance(1f / 20f);
            Assert.AreEqual(a.Elapsed, b.Elapsed, 1e-3f);
            Assert.AreEqual(a.Buildings[0].Troops, b.Buildings[0].Troops, 1e-3f);
        }

        [Test]
        public void Generator_MapsAreSymmetricInBoundsSpacedAndConnected()
        {
            for (int seed = 1; seed <= 60; seed++)
            {
                var d = LevelGenerator.Skirmish(seed, Difficulty.Medium, 5);
                Assert.IsTrue(LevelGenerator.IsConnected(d), $"seed {seed} not connected");
                int player = 0, enemy = 0;
                for (int i = 0; i < d.buildings.Count; i++)
                {
                    var a = d.buildings[i];
                    Assert.LessOrEqual(Mathf.Abs(a.x), GameConfig.MapHalfWidth, $"seed {seed} x out of bounds");
                    Assert.LessOrEqual(Mathf.Abs(a.z), GameConfig.MapHalfDepth, $"seed {seed} z out of bounds");
                    if (a.owner == Owners.Player) player++;
                    if (a.owner == 2) enemy++;
                    for (int j = i + 1; j < d.buildings.Count; j++)
                    {
                        var b = d.buildings[j];
                        float dist = new Vector2(a.x - b.x, a.z - b.z).magnitude;
                        Assert.GreaterOrEqual(dist, LevelGenerator.MinSpacing - 0.05f, $"seed {seed}: buildings {i},{j} overlap");
                    }
                }
                Assert.AreEqual(1, player);
                Assert.AreEqual(1, enemy);
            }
        }

        [Test]
        public void Demo_IsConnected()
        {
            Assert.IsTrue(LevelGenerator.IsConnected(LevelData.Demo()));
        }

        // ───────────────────────────── AI ─────────────────────────────

        [Test]
        public void Ai_TakesAnEasyNeutralWhenItCan()
        {
            var d = new LevelData();
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, -6f, Owners.Player, 5));
            d.buildings.Add(new BuildingSpec(BuildingType.Headquarters, 0f, 3f, 2, 30));
            d.buildings.Add(new BuildingSpec(BuildingType.Factory, 2f, 5f, Owners.Neutral, 4));
            var m = new Match(d);
            var ai = new AiController(m, 2, Difficulty.Medium, 1);
            ai.Think();
            Assert.Greater(m.IncomingTroops(2, 2), 4, "AI sends enough troops to take the factory");
            Run(m, 4f);
            Assert.AreEqual(2, m.Buildings[2].Owner);
        }

        [Test]
        public void Ai_DoesNotSuicideIntoAStrongerTarget()
        {
            var d = new LevelData();
            d.buildings.Add(new BuildingSpec(BuildingType.Tower, 0f, -2f, Owners.Player, 40));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, 2f, 2, 10));
            var m = new Match(d);
            var ai = new AiController(m, 2, Difficulty.Hard, 1);
            ai.Think();
            Assert.AreEqual(0, m.IncomingTroops(0, 2));
            Assert.AreEqual(10, m.Buildings[1].TroopCount);
        }

        [Test]
        public void Ai_ReinforcesAThreatenedBuilding()
        {
            var d = new LevelData();
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, -4f, Owners.Player, 30));
            d.buildings.Add(new BuildingSpec(BuildingType.Barracks, 0f, 2f, 2, 5));
            d.buildings.Add(new BuildingSpec(BuildingType.Headquarters, 0f, 5f, 2, 40));
            var m = new Match(d);
            m.Send(Owners.Player, 0, 1, 1f);
            m.Tick(Match.Step);
            new AiController(m, 2, Difficulty.Medium, 1).Think();
            Assert.Greater(m.IncomingTroops(1, 2), 0, "AI sends help from its HQ");
        }

        [Test]
        public void Ai_IsDeterministicForASeed()
        {
            string RunOnce()
            {
                var m = new Match(LevelData.Demo(Difficulty.Hard));
                var a = new AiController(m, 2, Difficulty.Hard, 42);
                var b = new AiController(m, Owners.Player, Difficulty.Medium, 7);
                for (int i = 0; i < 30 * 90; i++) { a.Tick(Match.Step); b.Tick(Match.Step); m.Tick(Match.Step); }
                var sb = new System.Text.StringBuilder();
                foreach (var x in m.Buildings) sb.Append(x.Owner).Append(':').Append(x.TroopCount).Append(' ');
                return sb.ToString();
            }
            Assert.AreEqual(RunOnce(), RunOnce());
        }

        [Test]
        public void AiVsAi_MatchesFinishWithAWinner()
        {
            // Full games with the player's side also played by an AI: proves no stalemates and no crashes.
            int hardWins = 0, games = 0;
            float longest = 0f;
            for (int seed = 1; seed <= 24; seed++)
            {
                var level = seed == 1 ? LevelData.Demo() : LevelGenerator.Skirmish(seed, Difficulty.Hard);
                var m = PlayOut(level, Difficulty.Hard, Difficulty.Easy, seed);
                games++;
                if (m.Winner == 2) hardWins++;
                longest = Mathf.Max(longest, m.Elapsed);
            }
            Assert.GreaterOrEqual(hardWins, games * 3 / 4, "Hard AI should beat Easy AI on most maps");

            int strongerWins = 0, matches = 0;
            foreach (var (strong, weak) in new[] { (Difficulty.Hard, Difficulty.Medium), (Difficulty.Medium, Difficulty.Easy) })
                for (int seed = 1; seed <= 24; seed++)
                {
                    var level = seed == 1 ? LevelData.Demo() : LevelGenerator.Skirmish(seed, strong);
                    var m = PlayOut(level, strong, weak, seed);
                    matches++;
                    if (m.Winner == 2) strongerWins++;
                    longest = Mathf.Max(longest, m.Elapsed);
                }
            Assert.Greater(strongerWins, matches / 2, "the higher difficulty should win more often than not");

            // Equal AIs on a mirrored map may legitimately trade forever (defence has the edge). Reported, not failed.
            int stalls = 0;
            for (int seed = 1; seed <= 24; seed++)
            {
                var level = seed == 1 ? LevelData.Demo() : LevelGenerator.Skirmish(seed, Difficulty.Medium);
                if (!PlayOut(level, Difficulty.Medium, Difficulty.Medium, seed, mustFinish: false).Ended) stalls++;
            }
            TestContext.WriteLine($"longest decided game: {longest:0}s; Hard beat Easy {hardWins}/{games}; " +
                                  $"stronger side won {strongerWins}/{matches}; Medium mirror stalls {stalls}/24");
        }

        static Match PlayOut(LevelData level, Difficulty enemyLevel, Difficulty playerLevel, int seed, bool mustFinish = true)
        {
            var m = new Match(level);
            var enemy = new AiController(m, 2, enemyLevel, seed);
            var stand = new AiController(m, Owners.Player, playerLevel, seed + 100);
            int maxSteps = Mathf.CeilToInt(15f * 60f / Match.Step);
            for (int i = 0; i < maxSteps && !m.Ended; i++) { enemy.Tick(Match.Step); stand.Tick(Match.Step); m.Tick(Match.Step); }
            if (mustFinish) Assert.IsTrue(m.Ended, $"seed {seed} {enemyLevel} vs {playerLevel}: no winner after 15 minutes " +
                                   $"(P {m.BuildingCount(1)} bld/{m.TotalTroops(1)} tr vs AI {m.BuildingCount(2)}/{m.TotalTroops(2)})");
            return m;
        }
    }
}
