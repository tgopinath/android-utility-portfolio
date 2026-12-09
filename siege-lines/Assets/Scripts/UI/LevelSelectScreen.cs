using System.Collections.Generic;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using UnityEngine;
using UnityEngine.UI;

namespace SiegeLines.UI
{
    /// <summary>
    /// Campaign map: six worlds, each a grid of level tiles with their stars. Locked tiles explain
    /// what opens them; the next level to play pulses. Scrolls to where you are.
    /// </summary>
    public class LevelSelectScreen : UiScreen
    {
        const int Columns = 5;
        const float Tile = 168f, Gap = 22f, SectionHeader = 120f;

        static readonly Color[] WorldColors =
        {
            new Color(0.36f, 0.72f, 0.36f), new Color(0.92f, 0.70f, 0.32f), new Color(0.55f, 0.75f, 0.95f),
            new Color(0.26f, 0.55f, 0.32f), new Color(0.58f, 0.60f, 0.66f), new Color(0.90f, 0.40f, 0.22f),
        };

        ScrollRect scroll;
        RectTransform content;
        Text starTotal;
        readonly List<(int level, Image bg, Image[] stars, Image lockIcon, Text number, RectTransform rt)> tiles =
            new List<(int, Image, Image[], Image, Text, RectTransform)>();
        float t;
        PressFeel[] feels;

        public int TileCount => tiles.Count;

        protected override void Build()
        {
            var bg = Ui.Image("Background", Root, null, new Color(0.08f, 0.11f, 0.2f, 0.97f), raycast: true);
            bg.rectTransform.Fill();

            var back = Ui.IconButton("Back", Safe, UiSprites.Home(), Theme.Neutral, () => Flow.ShowMenu());
            ((RectTransform)back.transform).Place(new Vector2(0f, 1f), new Vector2(28f, -28f), new Vector2(150f, 150f), new Vector2(0f, 1f));
            var title = Ui.Label("Title", Safe, "Campaign", Theme.H1);
            title.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, -40f), new Vector2(600f, 120f), new Vector2(0.5f, 1f));
            var starPill = Ui.Panel("StarPill", Safe, new Color(0f, 0f, 0f, 0.35f), 30);
            starPill.raycastTarget = false;
            starPill.rectTransform.Place(new Vector2(1f, 1f), new Vector2(-28f, -52f), new Vector2(250f, 96f), new Vector2(1f, 1f));
            var si = Ui.Image("Star", starPill.transform, UiSprites.Star(), Theme.Gold);
            si.rectTransform.Place(new Vector2(0f, 0.5f), new Vector2(18f, 0f), new Vector2(60f, 60f), new Vector2(0f, 0.5f));
            starTotal = Ui.Label("Total", starPill.transform, "0", Theme.Small);
            starTotal.rectTransform.Fill(80, 0, 14, 0);

            // scroll area
            var viewport = Ui.Rect("Viewport", Safe);
            viewport.Fill(0, 0, 0, 200);
            viewport.gameObject.AddComponent<RectMask2D>();
            var hit = viewport.gameObject.AddComponent<Image>(); // catches drags between tiles
            hit.color = new Color(0, 0, 0, 0);
            content = Ui.Rect("Content", viewport);
            content.anchorMin = new Vector2(0f, 1f); content.anchorMax = new Vector2(1f, 1f); content.pivot = new Vector2(0.5f, 1f);
            scroll = viewport.gameObject.AddComponent<ScrollRect>();
            scroll.content = content;
            scroll.viewport = viewport;
            scroll.horizontal = false;
            scroll.movementType = ScrollRect.MovementType.Elastic;
            scroll.scrollSensitivity = 40f;
            scroll.decelerationRate = 0.12f;

            float gridW = Columns * Tile + (Columns - 1) * Gap;
            float y = -20f;
            for (int w = 0; w < Campaign.WorldNames.Length; w++)
            {
                int first = w * Campaign.LevelsPerWorld + 1;
                int last = Mathf.Min(Campaign.Count, first + Campaign.LevelsPerWorld - 1);
                if (w == Campaign.WorldNames.Length - 1) last = Campaign.Count;
                if (first > Campaign.Count) break;

                var band = Ui.Panel("World " + (w + 1), content, WorldColors[w] * new Color(1, 1, 1, 0.9f), 30);
                band.raycastTarget = false;
                band.rectTransform.Place(new Vector2(0.5f, 1f), new Vector2(0f, y), new Vector2(gridW, 96f), new Vector2(0.5f, 1f));
                var wl = Ui.Label("Name", band.transform, $"World {w + 1} · {Campaign.WorldNames[w]}", Theme.Body, Theme.Text, TextAnchor.MiddleLeft);
                wl.rectTransform.Fill(34, 0, 20, 0);
                var range = Ui.Label("Range", band.transform, $"{first}–{last}", Theme.Small, new Color(1, 1, 1, 0.8f), TextAnchor.MiddleRight, bold: false);
                range.rectTransform.Fill(20, 0, 34, 0);
                y -= SectionHeader;

                for (int n = first; n <= last; n++)
                {
                    int k = n - first;
                    int col = k % Columns, row = k / Columns;
                    float x = -gridW / 2f + col * (Tile + Gap);
                    float ty = y - row * (Tile + Gap + 20f);
                    tiles.Add(MakeTile(n, new Vector2(x, ty)));
                }
                int rows = (last - first) / Columns + 1;
                y -= rows * (Tile + Gap + 20f) + 30f;
            }
            content.sizeDelta = new Vector2(0f, -y + 40f);
        }

        (int, Image, Image[], Image, Text, RectTransform) MakeTile(int n, Vector2 pos)
        {
            int level = n;
            var b = Ui.Button($"Level {n}", content, "", Theme.Neutral, () => Pick(level), fontSize: Theme.H2);
            var rt = (RectTransform)b.transform;
            rt.Place(new Vector2(0.5f, 1f), pos, new Vector2(Tile, Tile + 20f), new Vector2(0f, 1f));
            var label = b.transform.Find("Content/Label").GetComponent<Text>();
            label.text = n.ToString();
            label.rectTransform.Fill(0, 46, 0, 0);
            var stars = new Image[3];
            for (int i = 0; i < 3; i++)
            {
                var s = Ui.Image("Star" + i, b.transform, UiSprites.Star(), Theme.Gold);
                s.rectTransform.Place(new Vector2(0.5f, 0f), new Vector2((i - 1) * 44f, 34f), new Vector2(42f, 42f), new Vector2(0.5f, 0f));
                stars[i] = s;
            }
            var lockIcon = Ui.Image("Lock", b.transform, UiSprites.Lock(), new Color(1, 1, 1, 0.75f));
            lockIcon.rectTransform.Place(new Vector2(0.5f, 0.5f), new Vector2(0f, 14f), new Vector2(70f, 70f));
            return (n, (Image)b.targetGraphic, stars, lockIcon, label, rt);
        }

        void Pick(int n)
        {
            if (!Progress.IsUnlocked(n))
            {
                Flow.ShowToast($"Beat level {n - 1} to unlock level {n}");
                return;
            }
            Flow.PlayCampaign(n);
        }

        protected override void OnShow()
        {
            t = 0f;
            Refresh();
            // scroll so the next level sits about a third of the way down
            Canvas.ForceUpdateCanvases();
            int next = Progress.NextLevel;
            var tile = tiles[Mathf.Clamp(next - 1, 0, tiles.Count - 1)].rt;
            float target = Mathf.Max(0f, -tile.anchoredPosition.y - 300f);
            float max = Mathf.Max(1f, content.rect.height - ((RectTransform)scroll.viewport).rect.height);
            scroll.verticalNormalizedPosition = 1f - Mathf.Clamp01(target / max);
        }

        public void Refresh()
        {
            starTotal.text = $"{Progress.TotalStars}/{Campaign.Count * 3}";
            int next = Progress.NextLevel;
            foreach (var tile in tiles)
            {
                bool open = Progress.IsUnlocked(tile.level);
                int s = Progress.StarsFor(tile.level);
                bool isNext = tile.level == next && s == 0;
                tile.bg.color = !open ? new Color(0.24f, 0.28f, 0.38f) : isNext ? Theme.Primary : s > 0 ? Theme.Secondary : Theme.Neutral;
                tile.number.gameObject.SetActive(open);
                tile.lockIcon.gameObject.SetActive(!open);
                for (int i = 0; i < 3; i++)
                {
                    tile.stars[i].gameObject.SetActive(open);
                    tile.stars[i].color = i < s ? Theme.Gold : new Color(0f, 0f, 0f, 0.3f);
                }
            }
        }

        protected override void Update()
        {
            base.Update();
            if (!IsShown) return;
            t += Time.unscaledDeltaTime;
            int next = Progress.NextLevel;
            if (feels == null) { feels = new PressFeel[tiles.Count]; for (int i = 0; i < tiles.Count; i++) feels[i] = tiles[i].rt.GetComponent<PressFeel>(); }
            for (int i = 0; i < tiles.Count; i++)
            {
                var tile = tiles[i];
                var feel = feels[i];
                feel.Pulse = tile.level == next && Progress.StarsFor(next) == 0 ? 1f + Mathf.Sin(t * 4f) * 0.05f : 1f;
            }
        }
    }
}
