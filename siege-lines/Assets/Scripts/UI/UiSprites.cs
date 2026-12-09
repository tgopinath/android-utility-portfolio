using System;
using System.Collections.Generic;
using UnityEngine;

namespace SiegeLines.UI
{
    /// <summary>
    /// Every UI sprite is drawn in code from signed-distance shapes, anti-aliased, white so
    /// Image.color tints it. Nothing is imported. Generated once and cached.
    /// </summary>
    public static class UiSprites
    {
        static readonly Dictionary<string, Sprite> cache = new Dictionary<string, Sprite>();

        // ───────────────────────────── SDF helpers (negative = inside) ─────────────────────────────

        static float Circle(Vector2 p, Vector2 c, float r) => (p - c).magnitude - r;

        static float Box(Vector2 p, Vector2 c, Vector2 half, float r)
        {
            Vector2 q = new Vector2(Mathf.Abs(p.x - c.x), Mathf.Abs(p.y - c.y)) - half + new Vector2(r, r);
            return new Vector2(Mathf.Max(q.x, 0f), Mathf.Max(q.y, 0f)).magnitude + Mathf.Min(Mathf.Max(q.x, q.y), 0f) - r;
        }

        static float Segment(Vector2 p, Vector2 a, Vector2 b, float r)
        {
            Vector2 pa = p - a, ba = b - a;
            float h = Mathf.Clamp01(Vector2.Dot(pa, ba) / Mathf.Max(1e-6f, ba.sqrMagnitude));
            return (pa - ba * h).magnitude - r;
        }

        static float Polygon(Vector2 p, Vector2[] v)
        {
            float d = (p - v[0]).sqrMagnitude;
            float s = 1f;
            for (int i = 0, j = v.Length - 1; i < v.Length; j = i, i++)
            {
                Vector2 e = v[j] - v[i], w = p - v[i];
                Vector2 b = w - e * Mathf.Clamp01(Vector2.Dot(w, e) / e.sqrMagnitude);
                d = Mathf.Min(d, b.sqrMagnitude);
                bool c1 = p.y >= v[i].y, c2 = p.y < v[j].y, c3 = e.x * w.y > e.y * w.x;
                if ((c1 && c2 && c3) || (!c1 && !c2 && !c3)) s = -s;
            }
            return s * Mathf.Sqrt(d);
        }

        static Vector2[] Star(Vector2 c, float outer, float inner, int points, float rotDeg)
        {
            var v = new Vector2[points * 2];
            for (int i = 0; i < v.Length; i++)
            {
                float a = (rotDeg + 90f + i * 180f / points) * Mathf.Deg2Rad;
                float r = (i & 1) == 0 ? outer : inner;
                v[i] = c + new Vector2(Mathf.Cos(a), Mathf.Sin(a)) * r;
            }
            return v;
        }

        /// <summary>Rasterises an SDF (in pixel units over a size×size canvas) into a sprite.</summary>
        static Sprite Raster(string key, int size, Func<Vector2, float> sdf, Vector4 border = default, Func<Vector2, float> shade = null)
        {
            if (cache.TryGetValue(key, out var cached) && cached != null) return cached;
            var tex = new Texture2D(size, size, TextureFormat.RGBA32, false)
            {
                name = "ui_" + key,
                wrapMode = TextureWrapMode.Clamp,
                filterMode = FilterMode.Bilinear
            };
            var px = new Color32[size * size];
            for (int y = 0; y < size; y++)
                for (int x = 0; x < size; x++)
                {
                    var p = new Vector2(x + 0.5f, y + 0.5f);
                    float a = Mathf.Clamp01(0.5f - sdf(p));
                    float g = shade != null ? shade(p) : 1f;
                    px[y * size + x] = new Color(g, g, g, a);
                }
            tex.SetPixels32(px);
            tex.Apply(false, true);
            var sp = Sprite.Create(tex, new Rect(0, 0, size, size), new Vector2(0.5f, 0.5f), 100f, 0, SpriteMeshType.FullRect, border);
            sp.name = key;
            cache[key] = sp;
            return sp;
        }

        // ───────────────────────────── panels and buttons ─────────────────────────────

        /// <summary>Flat rounded rectangle, 9-sliced.</summary>
        public static Sprite Rounded(int radius = 32)
        {
            int size = radius * 2 + 8;
            float h = size * 0.5f;
            return Raster("rounded" + radius, size, p => Box(p, new Vector2(h, h), new Vector2(h - 1f, h - 1f), radius),
                          new Vector4(radius + 2, radius + 2, radius + 2, radius + 2));
        }

        /// <summary>
        /// Chunky casual button: rounded body with a darker bottom lip and a soft top highlight,
        /// so a single tint colour reads as a 3D pressable button. 9-sliced.
        /// </summary>
        public static Sprite Button()
        {
            const int r = 40, size = r * 2 + 24, lip = 12;
            float h = size * 0.5f;
            return Raster("button", size,
                p => Box(p, new Vector2(h, h), new Vector2(h - 1f, h - 1f), r),
                new Vector4(r + 2, r + 2 + lip, r + 2, r + 2),
                p =>
                {
                    if (p.y < lip + 2) return 0.68f;                       // lip
                    float inner = Box(p, new Vector2(h, h + lip * 0.5f), new Vector2(h - 1f, h - 1f - lip * 0.5f), r);
                    if (inner > -1f) return 0.68f;                         // edge of the lip
                    float top = Mathf.InverseLerp(size * 0.55f, size - 4f, p.y);
                    return Mathf.Lerp(1f, 1.0f, top) * (1f - 0.08f * (1f - top)); // gentle vertical falloff
                });
        }

        public static Sprite Circle(int size = 128) =>
            Raster("circle" + size, size, p => Circle(p, new Vector2(size * 0.5f, size * 0.5f), size * 0.5f - 1f));

        /// <summary>Soft round glow (radial falloff), for highlights and the tutorial finger.</summary>
        public static Sprite Glow()
        {
            const int size = 128;
            if (cache.TryGetValue("glow", out var s) && s != null) return s;
            var tex = new Texture2D(size, size, TextureFormat.RGBA32, false) { name = "ui_glow", wrapMode = TextureWrapMode.Clamp };
            var px = new Color32[size * size];
            for (int y = 0; y < size; y++)
                for (int x = 0; x < size; x++)
                {
                    float d = new Vector2(x + 0.5f - size / 2f, y + 0.5f - size / 2f).magnitude / (size / 2f);
                    float a = Mathf.Clamp01(1f - d);
                    px[y * size + x] = new Color(1, 1, 1, a * a);
                }
            tex.SetPixels32(px); tex.Apply(false, true);
            s = Sprite.Create(tex, new Rect(0, 0, size, size), new Vector2(0.5f, 0.5f));
            cache["glow"] = s;
            return s;
        }

        /// <summary>Vertical gradient strip (alpha from <paramref name="bottom"/> to <paramref name="top"/>), stretched behind screens.</summary>
        public static Sprite Gradient(float bottom, float top)
        {
            string key = $"grad{bottom:0.00}_{top:0.00}";
            if (cache.TryGetValue(key, out var s) && s != null) return s;
            var tex = new Texture2D(1, 64, TextureFormat.RGBA32, false) { name = "ui_" + key, wrapMode = TextureWrapMode.Clamp };
            for (int y = 0; y < 64; y++) tex.SetPixel(0, y, new Color(1, 1, 1, Mathf.Lerp(bottom, top, y / 63f)));
            tex.Apply(false, true);
            s = Sprite.Create(tex, new Rect(0, 0, 1, 64), new Vector2(0.5f, 0.5f));
            cache[key] = s;
            return s;
        }

        // ───────────────────────────── icons (128 px, white) ─────────────────────────────

        const int I = 128;
        static readonly Vector2 C = new Vector2(64f, 64f);

        public static Sprite Pause() => Raster("i_pause", I, p => Mathf.Min(Box(p, new Vector2(44, 64), new Vector2(12, 34), 6), Box(p, new Vector2(84, 64), new Vector2(12, 34), 6)));

        public static Sprite Play() => Raster("i_play", I, p => Polygon(p, new[] { new Vector2(42, 28), new Vector2(98, 64), new Vector2(42, 100) }) - 5f);

        public static Sprite Close() => Raster("i_close", I, p => Mathf.Min(Segment(p, new Vector2(36, 36), new Vector2(92, 92), 10), Segment(p, new Vector2(36, 92), new Vector2(92, 36), 10)));

        public static Sprite Home() => Raster("i_home", I, p =>
        {
            float roof = Polygon(p, new[] { new Vector2(20, 66), new Vector2(64, 106), new Vector2(108, 66) }) - 3f;
            float body = Box(p, new Vector2(64, 46), new Vector2(32, 26), 4);
            float door = Box(p, new Vector2(64, 34), new Vector2(10, 15), 3);
            return Mathf.Max(Mathf.Min(roof, body), -door);
        });

        public static Sprite Restart() => Raster("i_restart", I, p =>
        {
            Vector2 d = p - C;
            float ring = Mathf.Abs(d.magnitude - 34f) - 9f;
            float ang = Mathf.Atan2(d.y, d.x) * Mathf.Rad2Deg;              // gap at the top right
            float gap = (ang > 20f && ang < 75f) ? 1f : -1f;
            float arc = Mathf.Max(ring, gap * 40f);
            float head = Polygon(p, new[] { new Vector2(74, 110), new Vector2(108, 84), new Vector2(76, 70) }) - 2f;
            return Mathf.Min(arc, head);
        });

        public static Sprite Gear() => Raster("i_gear", I, p =>
        {
            Vector2 d = p - C;
            float a = Mathf.Atan2(d.y, d.x);
            float teeth = Mathf.Clamp(Mathf.Cos(a * 8f) * 3f, -1f, 1f);       // 8 squared-off teeth
            float outer = d.magnitude - (40f + teeth * 9f);
            float hole = 16f - d.magnitude;
            return Mathf.Max(outer, hole);
        });

        public static Sprite Star() => Raster("i_star", I, p => Polygon(p, Star(C + new Vector2(0, -2), 58f, 25f, 5, 0f)) - 2f);

        public static Sprite Check() => Raster("i_check", I, p => Mathf.Min(Segment(p, new Vector2(30, 64), new Vector2(54, 40), 11), Segment(p, new Vector2(54, 40), new Vector2(100, 88), 11)));

        public static Sprite Question() => Raster("i_help", I, p =>
        {
            Vector2 d = p - new Vector2(64, 80);
            float ang = Mathf.Atan2(d.y, d.x) * Mathf.Rad2Deg;           // keep the hook: from 160 deg round to -90 deg
            float arc = (ang > -90f && ang < 160f) ? Mathf.Abs(d.magnitude - 22f) - 9f : 99f;
            float stem = Segment(p, new Vector2(64, 58), new Vector2(64, 46), 9f);
            float dot = Circle(p, new Vector2(64, 24), 10f);
            return Mathf.Min(Mathf.Min(arc, stem), dot);
        });

        public static Sprite Sword() => Raster("i_sword", I, p =>
        {
            float blade = Polygon(p, new[] { new Vector2(56, 44), new Vector2(72, 44), new Vector2(72, 102), new Vector2(64, 116), new Vector2(56, 102) }) - 1f;
            float guard = Box(p, new Vector2(64, 40), new Vector2(26, 6), 4);
            float grip = Box(p, new Vector2(64, 24), new Vector2(6, 14), 3);
            float pommel = Circle(p, new Vector2(64, 8), 7);
            return Mathf.Min(Mathf.Min(blade, guard), Mathf.Min(grip, pommel));
        });

        public static Sprite Flag() => Raster("i_flag", I, p =>
        {
            float pole = Box(p, new Vector2(36, 64), new Vector2(5, 48), 3);
            float cloth = Polygon(p, new[] { new Vector2(40, 108), new Vector2(100, 92), new Vector2(40, 70) }) - 3f;
            return Mathf.Min(pole, cloth);
        });

        public static Sprite Clock() => Raster("i_clock", I, p =>
        {
            float ring = Mathf.Abs((p - C).magnitude - 40f) - 7f;
            float hands = Mathf.Min(Segment(p, C, C + new Vector2(0, 26), 6), Segment(p, C, C + new Vector2(20, 0), 6));
            return Mathf.Min(ring, hands);
        });

        public static Sprite Lock() => Raster("i_lock", I, p =>
        {
            float body = Box(p, new Vector2(64, 46), new Vector2(38, 30), 8);
            float shackle = Mathf.Max(Mathf.Abs((p - new Vector2(64, 78)).magnitude - 24f) - 8f, 70f - p.y);
            float hole = Circle(p, new Vector2(64, 48), 8f);
            return Mathf.Max(Mathf.Min(body, shackle), -hole);
        });

        public static Sprite Calendar() => Raster("i_calendar", I, p =>
        {
            float body = Box(p, new Vector2(64, 56), new Vector2(42, 38), 10);
            float top = Box(p, new Vector2(64, 82), new Vector2(42, 12), 6);
            float inner = Box(p, new Vector2(64, 46), new Vector2(32, 22), 4);
            float rings = Mathf.Min(Box(p, new Vector2(44, 100), new Vector2(5, 12), 3), Box(p, new Vector2(84, 100), new Vector2(5, 12), 3));
            return Mathf.Min(Mathf.Min(Mathf.Max(body, -inner), top), rings);
        });

        public static Sprite Coin() => Raster("i_coin", I, p =>
        {
            float outer = Circle(p, C, 54f);
            float rim = Mathf.Abs((p - C).magnitude - 40f) - 4f;
            float mark = Box(p, C, new Vector2(8f, 22f), 3f);
            return Mathf.Max(outer, -Mathf.Min(rim, mark));
        });

        public static Sprite Trophy() => Raster("i_trophy", I, p =>
        {
            float cup = Mathf.Max(Circle(p, new Vector2(64, 84), 34f), 84f - p.y - 2f);
            cup = Mathf.Min(cup, Box(p, new Vector2(64, 90), new Vector2(34, 14), 4));
            float bowl = Mathf.Min(cup, Circle(p, new Vector2(64, 78), 30f));
            float handles = Mathf.Min(Mathf.Abs((p - new Vector2(30, 86)).magnitude - 14f) - 5f, Mathf.Abs((p - new Vector2(98, 86)).magnitude - 14f) - 5f);
            float stem = Box(p, new Vector2(64, 44), new Vector2(7, 14), 2);
            float foot = Box(p, new Vector2(64, 24), new Vector2(26, 8), 4);
            return Mathf.Min(Mathf.Min(bowl, handles), Mathf.Min(stem, foot));
        });

        public static Sprite Shop() => Raster("i_shop", I, p =>
        {
            float bag = Box(p, new Vector2(64, 50), new Vector2(40, 34), 8);
            float handle = Mathf.Max(Mathf.Abs((p - new Vector2(64, 86)).magnitude - 20f) - 6f, 84f - p.y);
            return Mathf.Min(bag, handle);
        });

        /// <summary>Helmet silhouettes for the shop (0 cap, 1 plume, 2 horns, 3 crown).</summary>
        public static Sprite Helmet(int style) => Raster("i_helmet" + style, I, p =>
        {
            float dome = Mathf.Max(Circle(p, new Vector2(64, 52), 40f), 52f - p.y);
            float brim = Box(p, new Vector2(64, 50), new Vector2(46, 6), 3);
            float cap = Mathf.Min(dome, brim);
            switch (style)
            {
                case 1: return Mathf.Min(cap, Box(p, new Vector2(64, 104), new Vector2(8, 18), 6));
                case 2: return Mathf.Min(cap, Mathf.Min(Polygon(p, new[] { new Vector2(28, 70), new Vector2(8, 112), new Vector2(40, 80) }) - 2f,
                                                        Polygon(p, new[] { new Vector2(100, 70), new Vector2(120, 112), new Vector2(88, 80) }) - 2f));
                case 3:
                {
                    float band = Box(p, new Vector2(64, 50), new Vector2(42, 14), 3);
                    float points = Polygon(p, new[] { new Vector2(22, 60), new Vector2(30, 98), new Vector2(46, 70), new Vector2(64, 104), new Vector2(82, 70), new Vector2(98, 98), new Vector2(106, 60) }) - 2f;
                    return Mathf.Min(band, points);
                }
                default: return cap;
            }
        });

        /// <summary>Game emblem: a shield with a crenellated tower cut out of it.</summary>
        public static Sprite Emblem() => Raster("emblem", 256, EmblemSdf);

        /// <summary>The emblem's shape in a 256×256 space (negative inside). Shared with the app-icon baker.</summary>
        public static float EmblemSdf(Vector2 p)
        {
            var c = new Vector2(128, 128);
            // shield: rounded top box merged with a pointed bottom
            float top = Box(p, c + new Vector2(0, 30), new Vector2(92, 70), 26);
            float point = Polygon(p, new[] { new Vector2(36, 120), new Vector2(220, 120), new Vector2(128, 14) }) - 6f;
            float shield = Mathf.Min(top, point);
            float rim = Mathf.Abs(shield + 10f) - 5f;                  // inner outline
            // tower silhouette
            float body = Box(p, c + new Vector2(0, 4), new Vector2(34, 52), 2);
            float m1 = Box(p, c + new Vector2(-24, 66), new Vector2(10, 12), 2);
            float m2 = Box(p, c + new Vector2(0, 66), new Vector2(10, 12), 2);
            float m3 = Box(p, c + new Vector2(24, 66), new Vector2(10, 12), 2);
            float door = Box(p, c + new Vector2(0, -26), new Vector2(13, 22), 12);
            float tower = Mathf.Max(Mathf.Min(body, Mathf.Min(m1, Mathf.Min(m2, m3))), -door);
            // solid shield, with the tower and a thin inner outline cut out of it
            return Mathf.Max(Mathf.Max(shield, -tower), -rim);
        }
    }
}
