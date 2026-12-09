using System;
using System.Collections.Generic;
using SiegeLines.Core;
using SiegeLines.Services;
using UnityEngine;
using UnityEngine.UI;

namespace SiegeLines.UI
{
    /// <summary>Coin counter that updates itself whenever coins change.</summary>
    public class CoinPill : MonoBehaviour
    {
        Text text;
        float bump;
        RectTransform rt;

        public static CoinPill Create(RectTransform parent, Vector2 anchor, Vector2 pos)
        {
            var bg = Ui.Panel("Coins", parent, new Color(0f, 0f, 0f, 0.4f), 30);
            bg.raycastTarget = false;
            bg.rectTransform.Place(anchor, pos, new Vector2(250f, 96f), anchor);
            var icon = Ui.Image("Icon", bg.transform, UiSprites.Coin(), Theme.Gold);
            icon.rectTransform.Place(new Vector2(0f, 0.5f), new Vector2(16f, 0f), new Vector2(62f, 62f), new Vector2(0f, 0.5f));
            var pill = bg.gameObject.AddComponent<CoinPill>();
            pill.rt = bg.rectTransform;
            pill.text = Ui.Label("Amount", bg.transform, "0", Theme.Small);
            pill.text.rectTransform.Fill(84, 0, 14, 0);
            pill.Refresh();
            Wallet.Changed += pill.OnChanged;
            return pill;
        }

        void OnDestroy() => Wallet.Changed -= OnChanged;
        void OnEnable() => Refresh();
        void OnChanged(int delta) { Refresh(); if (delta > 0) bump = 1f; }
        public void Refresh() { if (text != null) text.text = Wallet.Coins.ToString("N0"); }

        void Update()
        {
            if (bump <= 0f) return;
            bump = Mathf.Max(0f, bump - Time.unscaledDeltaTime * 3f);
            float s = 1f + Mathf.Sin(bump * Mathf.PI) * 0.15f;
            rt.localScale = new Vector3(s, s, 1f);
        }
    }

    /// <summary>Cosmetics shop: team colour and helmets, bought with coins earned by playing.</summary>
    public class ShopScreen : UiScreen
    {
        readonly List<(string id, Image bg, Text price, Image coin)> tiles = new List<(string, Image, Text, Image)>();
        readonly List<Image> helmetIcons = new List<Image>();

        protected override void Build()
        {
            var bg = Ui.Image("Background", Root, null, new Color(0.08f, 0.11f, 0.2f, 0.97f), raycast: true);
            bg.rectTransform.Fill();
            var back = Ui.IconButton("Back", Safe, UiSprites.Home(), Theme.Neutral, () => Flow.ShowMenu());
            ((RectTransform)back.transform).Place(new Vector2(0f, 1f), new Vector2(28f, -28f), new Vector2(150f, 150f), new Vector2(0f, 1f));
            var title = Ui.Label("Title", Safe, "Shop", Theme.H1);
            title.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -40f), new Vector2(500f, 120f), new Vector2(0.5f, 1f));
            CoinPill.Create(Safe, new Vector2(1f, 1f), new Vector2(-28f, -52f));
            var note = Ui.Label("Note", Safe, "Looks only: nothing here changes how a battle plays.", Theme.Tiny, Theme.TextDim, bold: false);
            note.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -170f), new Vector2(900f, 50f), new Vector2(0.5f, 1f));

            const float w = 420f, h = 250f, gap = 24f;
            SectionLabel(Safe, "TEAM COLOUR", new Vector2(0f, -240f), w * 2 + gap);
            for (int i = 0; i < Cosmetics.Colors.Length; i++)
            {
                var item = Cosmetics.Colors[i];
                var pos = new Vector2((i % 2 == 0 ? -1 : 1) * (w + gap) / 2f, -300f - (i / 2) * (h + gap));
                var t = Tile(item.Id, item.Name, item.Price, pos, w, h);
                var sw = Ui.Image("Swatch", t.transform.Find("Content"), UiSprites.Circle(), item.Color);
                sw.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -8f), new Vector2(96f, 96f), new Vector2(0.5f, 1f));
            }
            float y2 = -300f - 2 * (h + gap) - 40f;
            SectionLabel(Safe, "HELMETS", new Vector2(0f, y2), w * 2 + gap);
            for (int i = 0; i < Cosmetics.Helmets.Length; i++)
            {
                var item = Cosmetics.Helmets[i];
                var pos = new Vector2((i % 2 == 0 ? -1 : 1) * (w + gap) / 2f, y2 - 60f - (i / 2) * (h + gap));
                var t = Tile(item.Id, item.Name, item.Price, pos, w, h);
                var ic = Ui.Image("Helmet", t.transform.Find("Content"), UiSprites.Helmet(item.Helmet), Cosmetics.PlayerColor);
                ic.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -4f), new Vector2(104f, 104f), new Vector2(0.5f, 1f));
                helmetIcons.Add(ic);
            }
        }

        Button Tile(string id, string name, int price, Vector2 pos, float w, float h)
        {
            var b = Ui.Button("Item " + id, Safe, "", Theme.Neutral, () => Pick(id), fontSize: Theme.Small);
            ((RectTransform)b.transform).Place(new Vector2(0.5f, 1f), pos, new Vector2(w, h), new Vector2(0.5f, 1f));
            var content = b.transform.Find("Content");
            var label = content.Find("Label").GetComponent<Text>();
            label.text = name;
            label.fontSize = Theme.Small;
            label.rectTransform.Place(new Vector2(0.5f, 0f), new Vector2(0f, 60f), new Vector2(w - 30f, 50f), new Vector2(0.5f, 0f));
            var priceText = Ui.Label("Price", content, "", Theme.Tiny, Theme.Gold);
            priceText.rectTransform.Place(new Vector2(0.5f, 0f), new Vector2(18f, 8f), new Vector2(w - 60f, 46f), new Vector2(0.5f, 0f));
            var coin = Ui.Image("Coin", content, UiSprites.Coin(), Theme.Gold);
            coin.rectTransform.Place(new Vector2(0.5f, 0f), new Vector2(-70f, 12f), new Vector2(36f, 36f), new Vector2(0.5f, 0f));
            tiles.Add((id, (Image)b.targetGraphic, priceText, coin));
            return b;
        }

        static Cosmetics.Item ItemFor(string id)
        {
            foreach (var c in Cosmetics.Colors) if (c.Id == id) return c;
            foreach (var h in Cosmetics.Helmets) if (h.Id == id) return h;
            return default;
        }

        static bool Owns(string id) => Cosmetics.OwnsColor(id) || Cosmetics.OwnsHelmet(id);
        static bool Equipped(string id) => Cosmetics.EquippedColor == id || Cosmetics.EquippedHelmet == id;

        void Pick(string id)
        {
            var item = ItemFor(id);
            if (Owns(id))
            {
                Cosmetics.BuyOrEquip(id);
                Refresh();
                return;
            }
            if (!Wallet.CanAfford(item.Price))
            {
                Flow.ShowToast($"You need {item.Price - Wallet.Coins} more coins. Win battles to earn them!");
                AudioService.Instance?.Play(Sfx.Denied, 0.6f);
                return;
            }
            Flow.Ask($"Buy {item.Name}?", $"{item.Price} coins. You have {Wallet.Coins}.", "Buy", () =>
            {
                if (Cosmetics.BuyOrEquip(id))
                {
                    AudioService.Instance?.Play(Sfx.Upgrade, 0.8f);
                    Flow.ShowToast($"{item.Name} equipped!");
                }
                Refresh();
            });
        }

        protected override void OnShow() => Refresh();

        public void Refresh()
        {
            foreach (var t in tiles)
            {
                var item = ItemFor(t.id);
                bool owned = Owns(t.id), equipped = Equipped(t.id);
                // owned tiles stay neutral so every swatch (blue included) reads clearly; equipped is the gold one
                t.bg.color = equipped ? Theme.Primary : owned ? Theme.PanelLight : Theme.Neutral;
                t.price.text = equipped ? "Equipped" : owned ? "Tap to use" : item.Price.ToString("N0");
                t.price.color = equipped || owned ? Theme.Text : Theme.Gold;
                t.coin.gameObject.SetActive(!owned);
            }
            foreach (var ic in helmetIcons) ic.color = Cosmetics.PlayerColor;
        }
    }

    /// <summary>Trophies with progress and coin rewards, plus the lifetime record.</summary>
    public class TrophiesScreen : UiScreen
    {
        readonly List<(Image fill, Text progress, Button claim, Image check, Image bg)> rows = new List<(Image, Text, Button, Image, Image)>();
        Text record;

        protected override void Build()
        {
            var bg = Ui.Image("Background", Root, null, new Color(0.08f, 0.11f, 0.2f, 0.97f), raycast: true);
            bg.rectTransform.Fill();
            var back = Ui.IconButton("Back", Safe, UiSprites.Home(), Theme.Neutral, () => Flow.ShowMenu());
            ((RectTransform)back.transform).Place(new Vector2(0f, 1f), new Vector2(28f, -28f), new Vector2(150f, 150f), new Vector2(0f, 1f));
            var title = Ui.Label("Title", Safe, "Trophies", Theme.H1);
            title.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -40f), new Vector2(600f, 120f), new Vector2(0.5f, 1f));
            CoinPill.Create(Safe, new Vector2(1f, 1f), new Vector2(-28f, -52f));

            var rec = Ui.Panel("Record", Safe, new Color(1f, 1f, 1f, 0.06f), 30);
            rec.raycastTarget = false;
            rec.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -200f), new Vector2(940f, 170f), new Vector2(0.5f, 1f));
            record = Ui.Label("RecordText", rec.transform, "", Theme.Small, Theme.Text, TextAnchor.MiddleCenter, bold: false);
            record.rectTransform.Fill(24, 8, 24, 8);

            var viewport = Ui.Rect("Viewport", Safe);
            viewport.Fill(0, 0, 0, 400);
            viewport.gameObject.AddComponent<RectMask2D>();
            var hit = viewport.gameObject.AddComponent<Image>();
            hit.color = new Color(0, 0, 0, 0);
            var content = Ui.Rect("Content", viewport);
            content.anchorMin = new Vector2(0f, 1f); content.anchorMax = new Vector2(1f, 1f); content.pivot = new Vector2(0.5f, 1f);
            var scroll = viewport.gameObject.AddComponent<ScrollRect>();
            scroll.content = content; scroll.viewport = viewport; scroll.horizontal = false;
            scroll.scrollSensitivity = 40f; scroll.decelerationRate = 0.12f;

            float y = -10f;
            for (int i = 0; i < Achievements.All.Count; i++)
            {
                var def = Achievements.All[i];
                int k = i;
                var row = Ui.Panel("Trophy " + i, content, Theme.Panel, 30);
                row.raycastTarget = false;
                row.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, y), new Vector2(940f, 170f), new Vector2(0.5f, 1f));
                var icon = Ui.Image("Icon", row.transform, UiSprites.Trophy(), Theme.Gold);
                icon.rectTransform.Place(new Vector2(0f, 0.5f), new Vector2(24f, 0f), new Vector2(88f, 88f), new Vector2(0f, 0.5f));
                var t = Ui.Label("Name", row.transform, def.Title, Theme.Body, Theme.Text, TextAnchor.UpperLeft);
                t.rectTransform.Place(new Vector2(0f, 1f), new Vector2(132f, -18f), new Vector2(520f, 60f), new Vector2(0f, 1f));
                var d = Ui.Label("Desc", row.transform, def.Description, Theme.Tiny, Theme.TextDim, TextAnchor.UpperLeft, bold: false);
                d.rectTransform.Place(new Vector2(0f, 1f), new Vector2(132f, -74f), new Vector2(520f, 44f), new Vector2(0f, 1f));
                var barBg = Ui.Image("Bar", row.transform, UiSprites.Rounded(10), new Color(0f, 0f, 0f, 0.35f));
                barBg.rectTransform.Place(new Vector2(0f, 0f), new Vector2(132f, 24f), new Vector2(460f, 22f), new Vector2(0f, 0f));
                var fill = Ui.Image("Fill", barBg.transform, UiSprites.Rounded(10), Theme.Good);
                fill.rectTransform.anchorMin = Vector2.zero; fill.rectTransform.anchorMax = new Vector2(0f, 1f);
                fill.rectTransform.offsetMin = fill.rectTransform.offsetMax = Vector2.zero;
                var prog = Ui.Label("Progress", row.transform, "", Theme.Tiny, Theme.TextDim, TextAnchor.MiddleLeft, bold: false);
                prog.rectTransform.Place(new Vector2(0f, 0f), new Vector2(604f, 14f), new Vector2(140f, 42f), new Vector2(0f, 0f));
                var claim = Ui.Button("Claim " + i, row.transform, $"+{def.Reward}", Theme.Primary, () => Claim(k), UiSprites.Coin(), Theme.Small);
                ((RectTransform)claim.transform).Place(new Vector2(1f, 0.5f), new Vector2(-20f, 0f), new Vector2(190f, 110f), new Vector2(1f, 0.5f));
                var check = Ui.Image("Done", row.transform, UiSprites.Check(), Theme.Good);
                check.rectTransform.Place(new Vector2(1f, 0.5f), new Vector2(-70f, 0f), new Vector2(80f, 80f), new Vector2(1f, 0.5f));
                rows.Add((fill, prog, claim, check, row));
                y -= 186f;
            }
            content.sizeDelta = new Vector2(0f, -y + 20f);
        }

        void Claim(int i)
        {
            int got = Achievements.Claim(i);
            if (got > 0)
            {
                AudioService.Instance?.Play(Sfx.Star);
                Flow.ShowToast($"+{got} coins");
            }
            Refresh();
            Flow.Menu?.Refresh();
        }

        protected override void OnShow() { Achievements.Evaluate(); Refresh(); }

        public void Refresh()
        {
            var s = Progress.Lifetime;
            int fast = Mathf.RoundToInt(s.fastestWin);
            record.text = $"Battles {s.battles}   ·   Wins {s.wins}   ·   Buildings taken {s.buildingsTaken:N0}\n" +
                          $"Enemies defeated {s.enemiesDefeated:N0}   ·   Fastest win {(fast > 0 ? $"{fast / 60}:{fast % 60:00}" : "–")}   ·   Trophies {Achievements.UnlockedCount}/{Achievements.All.Count}";
            for (int i = 0; i < rows.Count; i++)
            {
                var def = Achievements.All[i];
                int p = Achievements.ProgressOf(i);
                bool unlocked = Achievements.IsUnlocked(i), claimed = Achievements.IsClaimed(i);
                var r = rows[i];
                r.fill.rectTransform.anchorMax = new Vector2(Mathf.Clamp01(p / (float)def.Target), 1f);
                r.progress.text = $"{p:N0}/{def.Target:N0}";
                r.claim.gameObject.SetActive(unlocked && !claimed);
                r.check.gameObject.SetActive(claimed);
                r.bg.color = unlocked ? new Color(0.18f, 0.26f, 0.42f, 1f) : Theme.Panel;
            }
        }
    }

    /// <summary>Seven-day login reward: claim once a day, optionally doubled by a rewarded ad.</summary>
    public class DailyRewardScreen : UiScreen
    {
        protected override bool PopIn => true;
        readonly Image[] days = new Image[7];
        readonly Image[] ticks = new Image[7];
        Button doubleButton;

        protected override void Build()
        {
            var scrim = Scrim();
            scrim.gameObject.AddComponent<Button>().onClick.AddListener(Hide);
            scrim.gameObject.AddComponent<UiAction>().Action = Hide;
            var panel = Ui.Panel("Panel", Safe);
            panel.rectTransform.Place(new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(960f, 1120f));
            var p = panel.rectTransform;
            var title = Ui.Label("Title", p, "Daily reward", Theme.H1);
            title.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -50f), new Vector2(800f, 110f), new Vector2(0.5f, 1f));
            var sub = Ui.Label("Sub", p, "Come back every day for a bigger chest.", Theme.Small, Theme.TextDim, bold: false);
            sub.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -160f), new Vector2(860f, 56f), new Vector2(0.5f, 1f));

            const float w = 196f, h = 230f, gap = 18f;
            for (int i = 0; i < 7; i++)
            {
                bool lastRow = i >= 4;                 // 4 tiles on top, 3 below, each row centred
                int col = lastRow ? i - 4 : i;
                int perRow = lastRow ? 3 : 4;
                float rowW = perRow * w + (perRow - 1) * gap;
                float x = -rowW / 2f + col * (w + gap);
                var tile = Ui.Panel("Day " + (i + 1), p, Theme.PanelLight, 28);
                tile.raycastTarget = false;
                tile.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(x, -250f - (lastRow ? h + gap : 0f)), new Vector2(w, h), new Vector2(0f, 1f));
                var dl = Ui.Label("Day", tile.transform, $"Day {i + 1}", Theme.Tiny, Theme.TextDim);
                dl.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -12f), new Vector2(w, 44f), new Vector2(0.5f, 1f));
                var coin = Ui.Image("Coin", tile.transform, i == 6 ? UiSprites.Trophy() : UiSprites.Coin(), Theme.Gold);
                coin.rectTransform.Place(new Vector2(0.5f, 0.5f), new Vector2(0f, 4f), new Vector2(84f, 84f));
                var amt = Ui.Label("Amount", tile.transform, DailyReward.Calendar[i].ToString(), Theme.Body);
                amt.rectTransform.Place(new Vector2(0.5f, 0f), new Vector2(0f, 12f), new Vector2(w, 56f), new Vector2(0.5f, 0f));
                var tick = Ui.Image("Got", tile.transform, UiSprites.Check(), Theme.Good);
                tick.rectTransform.Place(new Vector2(1f, 1f), new Vector2(-8f, -8f), new Vector2(56f, 56f), new Vector2(1f, 1f));
                days[i] = tile;
                ticks[i] = tick;
            }

            var claim = Ui.Button("Claim", p, "Claim", Theme.Primary, () => Claim(false), UiSprites.Coin(), Theme.H2);
            ((RectTransform)claim.transform).Place(new Vector2(0.5f, 0f), new Vector2(0f, 210f), new Vector2(820f, 160f), new Vector2(0.5f, 0f));
            doubleButton = Ui.Button("ClaimDouble", p, "Watch an ad for double", Theme.Secondary, () => Claim(true), UiSprites.Play(), Theme.Small);
            ((RectTransform)doubleButton.transform).Place(new Vector2(0.5f, 0f), new Vector2(0f, 50f), new Vector2(820f, 130f), new Vector2(0.5f, 0f));
        }

        protected override void OnShow()
        {
            var today = DateTime.Now;
            int idx = DailyReward.TodayIndex(today);
            bool can = DailyReward.CanClaim(today);
            for (int i = 0; i < 7; i++)
            {
                bool got = i < idx || (!can && i == idx);
                ticks[i].gameObject.SetActive(got);
                days[i].color = i == idx && can ? Theme.Primary : got ? new Color(0.2f, 0.4f, 0.3f) : Theme.PanelLight;
            }
            doubleButton.gameObject.SetActive(can && Ads.IsReady); // no ad network, no ad button
        }

        void Claim(bool viaAd)
        {
            var today = DateTime.Now;
            if (!DailyReward.CanClaim(today)) { Hide(); return; }
            if (!viaAd) { Give(DailyReward.Claim(today, false)); return; }
            Ads.Show(Ads.DoubleDaily, ok =>
            {
                if (!DailyReward.CanClaim(today)) return;
                Give(DailyReward.Claim(today, ok));
                if (!ok) Flow.ShowToast("The ad didn't finish, so here's the normal reward");
            });
        }

        void Give(int amount)
        {
            if (amount <= 0) return;
            AudioService.Instance?.Play(Sfx.Capture);
            Haptics.Medium();
            Flow.ShowToast($"+{amount} coins!");
            Hide();
            Flow.Menu?.Refresh();
        }
    }
}
