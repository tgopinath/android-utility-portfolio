using System;
using System.Collections.Generic;
using System.Diagnostics;
using NUnit.Framework;
using SiegeLines.AI;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using UnityEngine;

namespace SiegeLines.Tests
{
    /// <summary>
    /// Phase 9 budgets, measured on the development Mac. Phones are roughly 5–10× slower, so the
    /// limits leave that much headroom inside a 16.7 ms (60 fps) frame.
    /// </summary>
    public class PerformanceTests
    {
        [SetUp] public void Setup() => GameEvents.ResetAll();
        [TearDown] public void Teardown() => GameEvents.ResetAll();

        static List<AiController> AllAi(Match m)
        {
            var list = new List<AiController> { new AiController(m, Owners.Player, Difficulty.Hard, 9) };
            foreach (var a in m.Level.ai) list.Add(new AiController(m, a.owner, Difficulty.Hard, a.owner));
            return list;
        }

        [Test]
        public void Simulation_WorstCaseLevel_FitsTheBudget()
        {
            var m = new Match(Campaign.Level(100));          // three enemies, the biggest map
            var ais = AllAi(m);
            var times = new List<double>();
            var sw = new Stopwatch();
            int maxSquads = 0;
            for (int i = 0; i < 30 * 120 && !m.Ended; i++)
            {
                sw.Restart();
                foreach (var ai in ais) ai.Tick(Match.Step);
                m.Tick(Match.Step);
                sw.Stop();
                times.Add(sw.Elapsed.TotalMilliseconds);
                maxSquads = Mathf.Max(maxSquads, m.Squads.Count);
            }
            times.Sort();
            double avg = 0; foreach (var t in times) avg += t; avg /= times.Count;
            double p99 = times[(int)(times.Count * 0.99)];
            TestContext.WriteLine($"tick avg {avg:0.000} ms, p99 {p99:0.000} ms, max squads {maxSquads}");
            Assert.Less(avg, 0.25, "average sim step (4 AIs) stays well under a millisecond");
            Assert.Less(p99, 1.5, "and so do the spikes");
        }

        [Test]
        public void Simulation_FourHundredSquads_StaysCheap()
        {
            var d = new LevelData();
            for (int i = 0; i < 10; i++)
            {
                // ten facing pairs 7.2 apart (inside the 7.5 send range), so columns march a while before meeting
                d.buildings.Add(new BuildingSpec(BuildingType.Barracks, -4f + i * 0.9f, -3.6f, Owners.Player, 200));
                d.buildings.Add(new BuildingSpec(BuildingType.Barracks, -4f + i * 0.9f, 3.6f, 2, 200));
            }
            d.buildings.Add(new BuildingSpec(BuildingType.Tower, 0f, 0f, 2, 20));
            var m = new Match(d);
            for (int i = 0; i < 20; i += 2)
            {
                Assert.AreEqual(SendResult.Ok, m.Send(1, i, i + 1, 1f));
                Assert.AreEqual(SendResult.Ok, m.Send(2, i + 1, i, 1f));
            }
            for (int i = 0; i < 60; i++) m.Tick(Match.Step); // two seconds: every order is still pouring out
            Assert.Greater(m.Squads.Count, 300, "hundreds of squads on the field");
            var sw = Stopwatch.StartNew();
            int ticks = 0;
            while (sw.ElapsedMilliseconds < 400 && m.Squads.Count > 100) { m.Tick(Match.Step); ticks++; }
            double per = sw.Elapsed.TotalMilliseconds / Mathf.Max(1, ticks);
            TestContext.WriteLine($"{ticks} ticks with ~{m.Squads.Count}+ squads: {per:0.000} ms each");
            Assert.Less(per, 0.6, "clash grid keeps hundreds of squads cheap");
        }

        // Unity's runtime doesn't implement GC.GetAllocatedBytesForCurrentThread, so measure the managed heap
        // directly. A short burst stays far below a collection, and a probe proves the measurement sees garbage.
        static long Heap() => UnityEngine.Profiling.Profiler.GetMonoUsedSizeLong();

        static bool AllocationCounterWorks()
        {
            GC.Collect();
            long a = Heap();
            var probe = new byte[64 * 1024];
            long b = Heap();
            GC.KeepAlive(probe);
            return b - a >= 32 * 1024;
        }

        [Test]
        public void BattleLoop_AllocatesNothing()
        {
            if (!AllocationCounterWorks()) Assert.Inconclusive("this runtime doesn't report allocations");
            var m = new Match(Campaign.Level(60));
            var ais = AllAi(m);
            for (int i = 0; i < 30 * 20; i++) { foreach (var ai in ais) ai.Tick(Match.Step); m.Tick(Match.Step); } // warm pools and routes
            // 60 s = 1,800 ticks. The heap grows in 8 KB pages, so a short window can't tell "nothing" from
            // "a little". Over this many ticks, even one small object per tick would add 40+ KB.
            const int ticks = 30 * 60;
            GC.Collect();
            long before = Heap();
            int ran = 0;
            for (; ran < ticks && !m.Ended; ran++) { foreach (var ai in ais) ai.Tick(Match.Step); m.Tick(Match.Step); }
            long bytes = Heap() - before;
            TestContext.WriteLine($"{ran / 30} s of battle with 3 AIs: heap grew {bytes} bytes ({bytes / (float)Mathf.Max(1, ran):0.0} B/tick)");
            Assert.Greater(ran, ticks / 2, "the battle ran long enough to measure");
            Assert.Less(bytes / (float)ran, 12f, "no per-tick garbage in the battle loop (pools, cached routes, reused comparers)");
        }

        [Test]
        public void BakedCampaign_LoadsInstantly_AndMatchesTheGenerator()
        {
            Campaign.ClearCache();
            var sw = Stopwatch.StartNew();
            var l50 = Campaign.Level(50);
            double first = sw.Elapsed.TotalMilliseconds;
            Assert.IsTrue(Campaign.UsingBaked, "the shipped bake is used");
            sw.Restart();
            for (int n = 1; n <= Campaign.Count; n++) Campaign.Level(n);
            double all = sw.Elapsed.TotalMilliseconds;
            TestContext.WriteLine($"first level {first:0.0} ms (includes reading the bake), all 100 {all:0.0} ms");
            Assert.Less(first, 120.0);
            Assert.Less(all, 60.0);

            // the bake must be exactly what the generator makes today, or it's stale
            var fresh = JsonUtility.FromJson<Campaign.Baked>(Campaign.BakeJson());
            for (int n = 1; n <= Campaign.Count; n++)
                Assert.AreEqual(JsonUtility.ToJson(fresh.levels[n - 1]), JsonUtility.ToJson(Campaign.Level(n)),
                    $"level {n} in the bake is stale: run Tools/unity.sh bake");
            Campaign.ClearCache();
        }

        [Test]
        public void DailyChallenge_BuildsOnAWorkerThread()
        {
            Campaign.ClearDailyCache();
            var day = new DateTime(2027, 1, 15);
            int mainThread = System.Threading.Thread.CurrentThread.ManagedThreadId;
            var task = Campaign.PrewarmDaily(day);
            Assert.IsTrue(task.Wait(20000));
            Assert.IsTrue(Campaign.DailyReady(day));
            var sw = Stopwatch.StartNew();
            var d = Campaign.Daily(day);
            Assert.Less(sw.Elapsed.TotalMilliseconds, 5.0, "ready instantly afterwards");
            Assert.IsTrue(d.IsDaily);
            Assert.AreEqual(mainThread, System.Threading.Thread.CurrentThread.ManagedThreadId);
        }
    }
}
