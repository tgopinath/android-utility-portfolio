using System;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.UI;

namespace SiegeLines.UI
{
    /// <summary>One place for colours and type sizes, so every screen looks like the same game.</summary>
    public static class Theme
    {
        public const int Layer = 5; // Unity's built-in "UI" layer

        public static readonly Color Ink = new Color(0.09f, 0.12f, 0.22f);           // panel base
        public static readonly Color Panel = new Color(0.12f, 0.17f, 0.30f, 0.96f);
        public static readonly Color PanelLight = new Color(0.20f, 0.27f, 0.44f, 1f);
        public static readonly Color Scrim = new Color(0.04f, 0.06f, 0.12f, 0.72f);
        public static readonly Color Text = new Color(1f, 0.98f, 0.94f);
        public static readonly Color TextDim = new Color(0.72f, 0.78f, 0.90f);
        public static readonly Color Gold = new Color(1f, 0.76f, 0.18f);
        public static readonly Color Primary = new Color(1f, 0.66f, 0.16f);          // main action (orange-gold)
        public static readonly Color Secondary = new Color(0.27f, 0.55f, 0.98f);     // blue
        public static readonly Color Neutral = new Color(0.40f, 0.47f, 0.62f);
        public static readonly Color Good = new Color(0.36f, 0.82f, 0.38f);
        public static readonly Color Bad = new Color(0.94f, 0.32f, 0.32f);

        // type scale at the 1080×1920 reference resolution
        public const int Display = 128;
        public const int H1 = 84;
        public const int H2 = 60;
        public const int Body = 46;
        public const int Small = 36;
        public const int Tiny = 30;

        static Font font;
        /// <summary>The game's typeface. Swap here to restyle every screen at once.</summary>
        public static Font Font => font != null ? font : (font = Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf"));
    }

    /// <summary>Marks a Button as wired to a real action. Tests use it to prove no button is a placeholder.</summary>
    public class UiAction : MonoBehaviour
    {
        public Action Action;
        public string Label;
        public void Invoke()
        {
            Services.AudioService.Instance?.Play(Services.Sfx.Click, 0.6f);
            Action?.Invoke();
        }
    }

    /// <summary>Squash-and-release feel for every button, independent of time scale (works while paused).</summary>
    public class PressFeel : MonoBehaviour, IPointerDownHandler, IPointerUpHandler, IPointerExitHandler
    {
        float target = 1f, current = 1f;
        /// <summary>Extra scale on top of the press feel (breathing, "play next" pulses).</summary>
        public float Pulse = 1f;
        public void OnPointerDown(PointerEventData e) => target = 0.92f;
        public void OnPointerUp(PointerEventData e) => target = 1f;
        public void OnPointerExit(PointerEventData e) => target = 1f;
        void Update()
        {
            current = Mathf.MoveTowards(current, target, Time.unscaledDeltaTime * 3f);
            float s = current * Pulse;
            transform.localScale = new Vector3(s, s, 1f);
        }
    }

    /// <summary>Small factory for code-built uGUI. Every object lands on the UI layer.</summary>
    public static class Ui
    {
        public static RectTransform Rect(string name, Transform parent)
        {
            var go = new GameObject(name, typeof(RectTransform));
            go.layer = Theme.Layer;
            var rt = (RectTransform)go.transform;
            rt.SetParent(parent, false);
            return rt;
        }

        /// <summary>Anchors a rect inside its parent. Anchor/pivot in 0..1, position and size in reference pixels.</summary>
        public static RectTransform Place(this RectTransform rt, Vector2 anchor, Vector2 pos, Vector2 size, Vector2? pivot = null)
        {
            rt.anchorMin = rt.anchorMax = anchor;
            rt.pivot = pivot ?? anchor;
            rt.anchoredPosition = pos;
            rt.sizeDelta = size;
            return rt;
        }

        /// <summary>Stretches to fill the parent with optional insets (left, bottom, right, top).</summary>
        public static RectTransform Fill(this RectTransform rt, float l = 0, float b = 0, float r = 0, float t = 0)
        {
            rt.anchorMin = Vector2.zero; rt.anchorMax = Vector2.one; rt.pivot = new Vector2(0.5f, 0.5f);
            rt.offsetMin = new Vector2(l, b); rt.offsetMax = new Vector2(-r, -t);
            return rt;
        }

        public static Image Image(string name, Transform parent, Sprite sprite, Color color, bool raycast = false)
        {
            var rt = Rect(name, parent);
            var img = rt.gameObject.AddComponent<Image>();
            img.sprite = sprite;
            img.color = color;
            img.raycastTarget = raycast;
            if (sprite != null && sprite.border != Vector4.zero) img.type = UnityEngine.UI.Image.Type.Sliced;
            return img;
        }

        public static Image Panel(string name, Transform parent, Color? color = null, int radius = 40) =>
            Image(name, parent, UiSprites.Rounded(radius), color ?? Theme.Panel, raycast: true);

        public static Text Label(string name, Transform parent, string text, int size, Color? color = null,
                                 TextAnchor align = TextAnchor.MiddleCenter, bool bold = true, bool shadow = true)
        {
            var rt = Rect(name, parent);
            var t = rt.gameObject.AddComponent<Text>();
            t.font = Theme.Font;
            t.text = text;
            t.fontSize = size;
            t.fontStyle = bold ? FontStyle.Bold : FontStyle.Normal;
            t.color = color ?? Theme.Text;
            t.alignment = align;
            t.horizontalOverflow = HorizontalWrapMode.Wrap;
            t.verticalOverflow = VerticalWrapMode.Overflow;
            t.raycastTarget = false;
            t.supportRichText = true;
            if (shadow)
            {
                var sh = rt.gameObject.AddComponent<Shadow>();
                sh.effectColor = new Color(0f, 0f, 0f, 0.35f);
                sh.effectDistance = new Vector2(0f, -Mathf.Max(2f, size * 0.06f));
            }
            return t;
        }

        /// <summary>A chunky tinted button with a label and/or icon. The action is required: no dead buttons.</summary>
        public static Button Button(string name, Transform parent, string label, Color color, Action action,
                                    Sprite icon = null, int fontSize = Theme.H2)
        {
            if (action == null) throw new ArgumentNullException(nameof(action), $"button '{name}' needs an action");
            var img = Image(name, parent, UiSprites.Button(), color, raycast: true);
            var btn = img.gameObject.AddComponent<Button>();
            btn.targetGraphic = img;
            var colors = btn.colors;
            colors.normalColor = Color.white;
            colors.highlightedColor = new Color(1.04f, 1.04f, 1.04f);
            colors.pressedColor = new Color(0.86f, 0.86f, 0.86f);
            colors.disabledColor = new Color(0.6f, 0.6f, 0.6f, 0.7f);
            colors.fadeDuration = 0.06f;
            btn.colors = colors;
            var tag = img.gameObject.AddComponent<UiAction>();
            tag.Action = action;
            tag.Label = string.IsNullOrEmpty(label) ? name : label;
            btn.onClick.AddListener(tag.Invoke);
            img.gameObject.AddComponent<PressFeel>();

            // content sits slightly above centre so it reads on the button face, not the lip
            var content = Rect("Content", img.transform).Fill(16, 22, 16, 8);
            if (icon != null && string.IsNullOrEmpty(label))
            {
                var ic = Image("Icon", content, icon, Theme.Text);
                ic.preserveAspect = true;
                ic.rectTransform.Fill(8, 8, 8, 8);
            }
            else if (icon != null)
            {
                var ic = Image("Icon", content, icon, Theme.Text);
                ic.preserveAspect = true;
                ic.rectTransform.anchorMin = new Vector2(0f, 0.1f); ic.rectTransform.anchorMax = new Vector2(0f, 0.9f);
                ic.rectTransform.pivot = new Vector2(0f, 0.5f);
                ic.rectTransform.sizeDelta = new Vector2(fontSize * 1.1f, 0f);
                ic.rectTransform.anchoredPosition = new Vector2(18f, 0f);
                var t = Label("Label", content, label, fontSize);
                t.rectTransform.Fill(fontSize * 1.3f, 0, 0, 0);
            }
            else
            {
                var t = Label("Label", content, label, fontSize);
                t.rectTransform.Fill();
            }
            return btn;
        }

        /// <summary>Round icon-only button.</summary>
        public static Button IconButton(string name, Transform parent, Sprite icon, Color color, Action action) =>
            Button(name, parent, null, color, action, icon);

        public static CanvasGroup Group(GameObject go)
        {
            var g = go.GetComponent<CanvasGroup>();
            return g != null ? g : go.AddComponent<CanvasGroup>();
        }
    }
}
