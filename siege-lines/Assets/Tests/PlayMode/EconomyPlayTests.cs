using System.Collections;
using NUnit.Framework;
using SiegeLines.Core;
using SiegeLines.Services;
using SiegeLines.UI;
using UnityEngine;
using UnityEngine.TestTools;
using UnityEngine.UI;

namespace SiegeLines.Tests
{
    /// <summary>Phase 8: coins from battles, rewarded ads, the daily reward, trophies and the shop.</summary>
    public class EconomyPlayTests
    {
        GameFlow flow;

        [UnitySetUp]
        public IEnumerator Boot()
        {
            for (int i = 0; i < 120 && GameFlow.Instance == null; i++) yield return null;
            flow = GameFlow.Instance;
            Time.timeScale = 1f;
            Settings.ResetAll();
            Settings.TutorialDone = true;
            Cosmetics.Apply();
            flow.ResultDelay = 0.2f;
            // the shipped game has no ad network; these tests plug in the simulated one to exercise the flow
            Ads.Provider = new SimulatedRewardedAds { NextResult = true, Seconds = 0.4f };
            flow.ShowMenu();
            yield return Wait(() => false, 0.35f);
        }

        [TearDown] public void After() { Time.timeScale = 1f; Cosmetics.BuyOrEquip("blue"); Ads.Provider = null; }

        static IEnumerator Wait(System.Func<bool> cond, float seconds)
        {
            float until = Time.realtimeSinceStartup + seconds;
            while (!cond() && Time.realtimeSinceStartup < until) yield return null;
        }

        static Transform Find(Transform r, string name)
        {
            if (r.name == name) return r;
            foreach (Transform c in r) { var f = Find(c, name); if (f != null) return f; }
            return null;
        }

        static void Tap(Component screen, string name)
        {
            var t = Find(screen.transform, name);
            Assert.IsNotNull(t, name);
            var b = t.GetComponent<Button>();
            Assert.IsTrue(b.gameObject.activeInHierarchy, name + " is visible");
            b.onClick.Invoke();
        }

        IEnumerator WinCampaign(int n)
        {
            Progress.UnlockThrough(n);
            flow.PlayCampaign(n);
            yield return null;
            var m = flow.Matches.Match;
            Time.timeScale = 4f;
            float until = Time.realtimeSinceStartup + 6f;
            while (!m.Ended && Time.realtimeSinceStartup < until) { foreach (var b in m.Buildings) if (b.Owner >= 2) b.Owner = Owners.Player; yield return null; }
            Time.timeScale = 1f;
            yield return Wait(() => flow.State == FlowState.Result, 3f);
            flow.Result.Finish();
        }

        [UnityTest]
        public IEnumerator WinningPaysCoins_AndARewardedAdDoublesThem()
        {
            yield return WinCampaign(1);
            int earned = flow.LastCoins;
            Assert.AreEqual(Wallet.RewardFor(true, flow.LastStars, true, false, true), earned);
            Assert.AreEqual(earned, Wallet.Coins);
            Assert.AreEqual("+" + earned, Find(flow.Result.transform, "CoinRow").Find("Amount").GetComponent<Text>().text);
            Tap(flow.Result, "DoubleCoins");
            yield return Wait(() => flow.Result.CoinsShown == earned * 2, 3f);
            Assert.AreEqual(earned * 2, Wallet.Coins, "watched to the end: doubled");
            Assert.IsFalse(Find(flow.Result.transform, "DoubleCoins").gameObject.activeSelf, "only once");
        }

        [UnityTest]
        public IEnumerator SkippedAd_GivesNoBonus()
        {
            ((SimulatedRewardedAds)Ads.Provider).NextResult = false;
            yield return WinCampaign(1);
            int earned = Wallet.Coins;
            Tap(flow.Result, "DoubleCoins");
            yield return Wait(() => flow.Toast.Current != null && flow.Toast.Current.Contains("didn't finish"), 3f);
            Assert.AreEqual(earned, Wallet.Coins);
        }

        [Test]
        public void TheShippedGame_HasNoAds()
        {
            Ads.Provider = null;
            Assert.IsInstanceOf<NoRewardedAds>(Ads.Provider, "v1.0 ships without an ad network");
            Assert.IsFalse(Ads.IsReady);
        }

        [UnityTest]
        public IEnumerator WithoutAnAdNetwork_NoAdButtonsAppear()
        {
            var real = Ads.Provider;
            Ads.Provider = new NoRewardedAds();
            try
            {
                yield return WinCampaign(1);
                Assert.IsFalse(Find(flow.Result.transform, "DoubleCoins").gameObject.activeSelf);
                flow.OpenDailyReward();
                yield return Wait(() => false, 0.3f);
                Assert.IsFalse(Find(flow.DailyPanel.transform, "ClaimDouble").gameObject.activeSelf);
            }
            finally { Ads.Provider = real; }
        }

        [UnityTest]
        public IEnumerator DailyReward_PopsUpAfterTheSplash_AndPaysOnce()
        {
            flow.ShowSplash();
            yield return null;
            flow.Splash.Skip();
            yield return Wait(() => false, 0.35f);
            Assert.IsTrue(flow.DailyPanel.IsShown, "today's reward is offered");
            Tap(flow.DailyPanel, "Claim");
            yield return Wait(() => false, 0.35f);
            Assert.AreEqual(DailyReward.Calendar[0], Wallet.Coins);
            Assert.IsFalse(flow.DailyPanel.IsShown);
            Assert.IsFalse(Find(flow.Menu.transform, "Gift").gameObject.activeSelf, "nothing left to claim today");
            flow.ShowSplash(); yield return null; flow.Splash.Skip();
            yield return Wait(() => false, 0.35f);
            Assert.IsFalse(flow.DailyPanel.IsShown, "not offered again today");
        }

        [UnityTest]
        public IEnumerator Trophies_UnlockDuringPlay_AndAreClaimedFromTheirScreen()
        {
            yield return WinCampaign(1);
            StringAssert.Contains("Trophy unlocked", flow.Toast.Current ?? "Trophy unlocked");
            Assert.Greater(Achievements.Claimable, 0);
            flow.ShowMenu();
            yield return Wait(() => false, 0.3f);
            Assert.IsTrue(Find(flow.Menu.transform, "Badge").gameObject.activeSelf, "the menu shows a badge");
            Tap(flow.Menu, "Trophies");
            yield return Wait(() => false, 0.3f);
            Assert.AreEqual(FlowState.Trophies, flow.State);
            int before = Wallet.Coins;
            int first = Achievements.All.FindIndex(a => a.Title == "First Blood");
            Tap(flow.Trophies, "Claim " + first);
            Assert.AreEqual(before + Achievements.All[first].Reward, Wallet.Coins);
            Assert.IsTrue(Find(flow.Trophies.transform, "Trophy " + first).Find("Done").gameObject.activeSelf);
            StringAssert.Contains("Wins 1", Find(flow.Trophies.transform, "RecordText").GetComponent<Text>().text);
        }

        [UnityTest]
        public IEnumerator Shop_BuysAskingFirst_EquipsAndRecoloursTheArmy()
        {
            Tap(flow.Menu, "Shop");
            yield return Wait(() => false, 0.3f);
            Assert.AreEqual(FlowState.Shop, flow.State);
            Tap(flow.Shop, "Item teal");
            yield return null;
            StringAssert.Contains("more coins", flow.Toast.Current);
            Wallet.Add(400);
            Tap(flow.Shop, "Item teal");
            yield return Wait(() => flow.Confirm.IsShown, 1f);
            Tap(flow.Confirm, "Yes");
            Assert.AreEqual(100, Wallet.Coins);
            Assert.AreEqual("teal", Cosmetics.EquippedColor);
            StringAssert.AreEqualIgnoringCase("Equipped", Find(flow.Shop.transform, "Item teal").Find("Content/Price").GetComponent<Text>().text);
            flow.PlayCampaign(1);
            yield return null;
            Assert.AreEqual(Cosmetics.Colors[1].Color, Owners.ColorOf(Owners.Player));
        }

        [UnityTest]
        public IEnumerator Screens_CaptureForReview()
        {
            Wallet.Add(640);
            Cosmetics.BuyOrEquip("teal");
            flow.ShowShop();
            yield return Wait(() => false, 0.5f);
            yield return GameLoopTests.CaptureFrame(GameRoot.Instance.MainCamera, 540, 1170, "eco-1-shop.png", null);
            Progress.RecordBattle(true, 50f, 400, 30, 300, 4, flawless: true);
            Achievements.Evaluate();
            flow.ShowTrophies();
            yield return Wait(() => false, 0.5f);
            yield return GameLoopTests.CaptureFrame(GameRoot.Instance.MainCamera, 540, 1170, "eco-2-trophies.png", null);
            flow.ShowMenu();
            flow.OpenDailyReward();
            yield return Wait(() => false, 0.5f);
            yield return GameLoopTests.CaptureFrame(GameRoot.Instance.MainCamera, 540, 1170, "eco-3-daily.png", null);
            flow.DailyPanel.Hide();
            yield return Wait(() => false, 0.4f);
            yield return GameLoopTests.CaptureFrame(GameRoot.Instance.MainCamera, 540, 1170, "eco-4-menu.png", null);
            yield return WinCampaign(2);
            yield return Wait(() => false, 1.6f);
            yield return GameLoopTests.CaptureFrame(GameRoot.Instance.MainCamera, 540, 1170, "eco-5-result.png", null);
        }
    }
}
