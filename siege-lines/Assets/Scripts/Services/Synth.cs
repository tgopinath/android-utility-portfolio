using System;
using UnityEngine;

namespace SiegeLines.Services
{
    /// <summary>
    /// A tiny offline synthesiser. Every sound in the game is rendered here from oscillators,
    /// noise, envelopes and a low-pass filter, so there are no audio files to import or license.
    /// Pure C# on float arrays: safe to run on a worker thread.
    /// </summary>
    public static class Synth
    {
        public const int Rate = 22050;

        public enum Wave { Sine, Triangle, Square, Saw, Noise }

        public static float Osc(Wave w, float phase, ref uint noise)
        {
            phase -= Mathf.Floor(phase);
            switch (w)
            {
                case Wave.Sine: return Mathf.Sin(phase * 2f * Mathf.PI);
                case Wave.Triangle: return 1f - 4f * Mathf.Abs(phase - 0.5f);
                case Wave.Square: return phase < 0.5f ? 1f : -1f;
                case Wave.Saw: return 2f * phase - 1f;
                default:
                    noise ^= noise << 13; noise ^= noise >> 17; noise ^= noise << 5; // xorshift
                    return (noise / (float)uint.MaxValue) * 2f - 1f;
            }
        }

        /// <summary>Attack-decay envelope: rises over <paramref name="attack"/>, then decays exponentially.</summary>
        public static float Env(float t, float attack, float decay) =>
            t < attack ? t / Mathf.Max(1e-4f, attack) : Mathf.Exp(-(t - attack) / Mathf.Max(1e-4f, decay));

        public static float Midi(float note) => 440f * Mathf.Pow(2f, (note - 69f) / 12f);

        /// <summary>One voice: frequency sweeps from <paramref name="f0"/> to <paramref name="f1"/> (exponentially).</summary>
        public static void Tone(float[] buf, float start, float length, Wave w, float f0, float f1, float gain,
                                float attack = 0.005f, float decay = 0.15f, float cutoff = 1f, uint seed = 1)
        {
            int s0 = Mathf.Clamp((int)(start * Rate), 0, buf.Length);
            int n = Mathf.Clamp((int)(length * Rate), 0, buf.Length - s0);
            double phase = 0;
            uint noise = seed | 1u;
            float lp = 0f;
            float a = Mathf.Clamp01(cutoff);
            bool sweep = Mathf.Abs(f1 - f0) > 1e-3f;
            float ratio = f1 / Mathf.Max(1f, f0);
            for (int i = 0; i < n; i++)
            {
                float t = i / (float)Rate;
                float f = f0;
                if (sweep) f = f0 * Mathf.Pow(ratio, n > 1 ? i / (float)(n - 1) : 0f);
                phase += f / Rate;
                float x = Osc(w, (float)phase, ref noise);
                lp += a * (x - lp);                                    // one-pole low-pass
                float fade = Mathf.Clamp01((n - i) / (Rate * 0.004f)); // no click at the end
                buf[s0 + i] += lp * gain * Env(t, attack, decay) * fade;
            }
        }

        /// <summary>Soft clip and normalise so nothing distorts.</summary>
        public static float[] Finish(float[] buf, float peak = 0.9f)
        {
            float max = 1e-6f;
            for (int i = 0; i < buf.Length; i++)
            {
                float x = buf[i];
                x = x / (1f + Mathf.Abs(x) * 0.25f);                    // gentle saturation
                buf[i] = x;
                max = Mathf.Max(max, Mathf.Abs(x));
            }
            float g = peak / max;
            if (g < 1f) for (int i = 0; i < buf.Length; i++) buf[i] *= g;
            return buf;
        }

        public static float[] Buffer(float seconds) => new float[Mathf.CeilToInt(seconds * Rate)];
    }

    /// <summary>Every sound effect in the game, as a recipe.</summary>
    public enum Sfx
    {
        Click, Select, Send, Arrive, Capture, CaptureLost, Clash, TowerShot, Upgrade, Denied,
        Star, Victory, Defeat, Toast, Countdown
    }

    /// <summary>Recipes for every effect. Each returns finished mono samples at <see cref="Synth.Rate"/>.</summary>
    public static class SoundBank
    {
        public static float[] Render(Sfx s)
        {
            switch (s)
            {
                case Sfx.Click:
                {
                    var b = Synth.Buffer(0.07f);
                    Synth.Tone(b, 0, 0.07f, Synth.Wave.Triangle, 1400f, 900f, 0.6f, 0.001f, 0.025f, 0.6f);
                    return Synth.Finish(b, 0.5f);
                }
                case Sfx.Select:
                {
                    var b = Synth.Buffer(0.12f);
                    Synth.Tone(b, 0, 0.12f, Synth.Wave.Sine, 660f, 990f, 0.7f, 0.002f, 0.05f);
                    return Synth.Finish(b, 0.5f);
                }
                case Sfx.Send:
                {
                    var b = Synth.Buffer(0.35f);
                    Synth.Tone(b, 0, 0.35f, Synth.Wave.Noise, 1, 1, 0.5f, 0.03f, 0.12f, 0.25f, 7);   // whoosh
                    Synth.Tone(b, 0, 0.25f, Synth.Wave.Sine, 300f, 600f, 0.35f, 0.01f, 0.1f);
                    return Synth.Finish(b, 0.6f);
                }
                case Sfx.Arrive:
                {
                    var b = Synth.Buffer(0.2f);
                    Synth.Tone(b, 0, 0.2f, Synth.Wave.Sine, 180f, 70f, 0.9f, 0.002f, 0.06f);         // thud
                    Synth.Tone(b, 0, 0.06f, Synth.Wave.Noise, 1, 1, 0.3f, 0.001f, 0.02f, 0.4f, 3);
                    return Synth.Finish(b, 0.55f);
                }
                case Sfx.Clash:
                {
                    var b = Synth.Buffer(0.25f);
                    Synth.Tone(b, 0, 0.25f, Synth.Wave.Noise, 1, 1, 0.8f, 0.001f, 0.05f, 0.7f, 11);
                    Synth.Tone(b, 0, 0.18f, Synth.Wave.Square, 2200f, 1500f, 0.12f, 0.001f, 0.04f, 0.5f); // clang
                    Synth.Tone(b, 0.03f, 0.15f, Synth.Wave.Square, 2900f, 2100f, 0.08f, 0.001f, 0.03f, 0.5f);
                    return Synth.Finish(b, 0.6f);
                }
                case Sfx.TowerShot:
                {
                    var b = Synth.Buffer(0.16f);
                    Synth.Tone(b, 0, 0.16f, Synth.Wave.Square, 1800f, 300f, 0.35f, 0.001f, 0.05f, 0.35f);
                    Synth.Tone(b, 0, 0.05f, Synth.Wave.Noise, 1, 1, 0.3f, 0.001f, 0.015f, 0.8f, 5);
                    return Synth.Finish(b, 0.45f);
                }
                case Sfx.Capture:
                {
                    var b = Synth.Buffer(0.7f);
                    float[] notes = { 72, 76, 79, 84 }; // C E G C
                    for (int i = 0; i < notes.Length; i++)
                    {
                        float f = Synth.Midi(notes[i]);
                        Synth.Tone(b, i * 0.07f, 0.45f, Synth.Wave.Triangle, f, f, 0.45f, 0.004f, 0.22f);
                        Synth.Tone(b, i * 0.07f, 0.35f, Synth.Wave.Sine, f * 2f, f * 2f, 0.15f, 0.004f, 0.12f);
                    }
                    Synth.Tone(b, 0, 0.25f, Synth.Wave.Sine, 120f, 60f, 0.5f, 0.002f, 0.1f);
                    return Synth.Finish(b, 0.8f);
                }
                case Sfx.CaptureLost:
                {
                    var b = Synth.Buffer(0.6f);
                    float[] notes = { 67, 63, 60 };
                    for (int i = 0; i < notes.Length; i++)
                    {
                        float f = Synth.Midi(notes[i]);
                        Synth.Tone(b, i * 0.11f, 0.4f, Synth.Wave.Saw, f, f * 0.98f, 0.3f, 0.005f, 0.2f, 0.25f);
                    }
                    return Synth.Finish(b, 0.65f);
                }
                case Sfx.Upgrade:
                {
                    var b = Synth.Buffer(0.8f);
                    for (int i = 0; i < 6; i++)
                    {
                        float f = Synth.Midi(76 + i * 2);
                        Synth.Tone(b, i * 0.05f, 0.5f, Synth.Wave.Sine, f, f, 0.35f, 0.002f, 0.25f);
                    }
                    Synth.Tone(b, 0, 0.6f, Synth.Wave.Noise, 1, 1, 0.08f, 0.05f, 0.25f, 0.9f, 17); // shimmer
                    return Synth.Finish(b, 0.7f);
                }
                case Sfx.Denied:
                {
                    var b = Synth.Buffer(0.22f);
                    Synth.Tone(b, 0, 0.1f, Synth.Wave.Square, 220f, 200f, 0.3f, 0.002f, 0.06f, 0.3f);
                    Synth.Tone(b, 0.11f, 0.1f, Synth.Wave.Square, 180f, 160f, 0.3f, 0.002f, 0.06f, 0.3f);
                    return Synth.Finish(b, 0.5f);
                }
                case Sfx.Star:
                {
                    var b = Synth.Buffer(0.5f);
                    Synth.Tone(b, 0, 0.5f, Synth.Wave.Sine, Synth.Midi(88), Synth.Midi(88), 0.5f, 0.002f, 0.2f);
                    Synth.Tone(b, 0, 0.5f, Synth.Wave.Sine, Synth.Midi(95), Synth.Midi(95), 0.25f, 0.002f, 0.15f);
                    return Synth.Finish(b, 0.6f);
                }
                case Sfx.Victory:
                {
                    var b = Synth.Buffer(2.0f);
                    float[] mel = { 72, 76, 79, 84, 79, 84, 88 };
                    float[] at = { 0f, 0.13f, 0.26f, 0.39f, 0.6f, 0.75f, 0.9f };
                    for (int i = 0; i < mel.Length; i++)
                    {
                        float f = Synth.Midi(mel[i]);
                        float len = i == mel.Length - 1 ? 1.0f : 0.3f;
                        Synth.Tone(b, at[i], len, Synth.Wave.Triangle, f, f, 0.45f, 0.005f, i == mel.Length - 1 ? 0.6f : 0.18f);
                        Synth.Tone(b, at[i], len, Synth.Wave.Square, f, f, 0.08f, 0.005f, 0.15f, 0.3f);
                    }
                    foreach (var n in new float[] { 48, 55, 60, 64 })
                        Synth.Tone(b, 0.9f, 1.1f, Synth.Wave.Saw, Synth.Midi(n), Synth.Midi(n), 0.12f, 0.05f, 0.6f, 0.15f);
                    return Synth.Finish(b, 0.85f);
                }
                case Sfx.Defeat:
                {
                    var b = Synth.Buffer(1.8f);
                    float[] mel = { 67, 65, 63, 60 };
                    for (int i = 0; i < mel.Length; i++)
                    {
                        float f = Synth.Midi(mel[i]);
                        Synth.Tone(b, i * 0.3f, i == 3 ? 1.0f : 0.35f, Synth.Wave.Triangle, f, f * (i == 3 ? 0.97f : 1f), 0.45f, 0.01f, i == 3 ? 0.5f : 0.22f);
                    }
                    Synth.Tone(b, 0.9f, 0.9f, Synth.Wave.Saw, Synth.Midi(36), Synth.Midi(36), 0.2f, 0.05f, 0.5f, 0.1f);
                    return Synth.Finish(b, 0.8f);
                }
                case Sfx.Toast:
                {
                    var b = Synth.Buffer(0.15f);
                    Synth.Tone(b, 0, 0.15f, Synth.Wave.Sine, 520f, 520f, 0.5f, 0.003f, 0.06f);
                    return Synth.Finish(b, 0.35f);
                }
                default:
                {
                    var b = Synth.Buffer(0.12f);
                    Synth.Tone(b, 0, 0.12f, Synth.Wave.Sine, 880f, 880f, 0.5f, 0.002f, 0.05f);
                    return Synth.Finish(b, 0.5f);
                }
            }
        }
    }

    /// <summary>Two seamless music loops (menu and battle) built from chords, bass, arpeggios and drums.</summary>
    public static class MusicBank
    {
        public enum Track { Menu, Battle }

        public static float[] Render(Track track)
        {
            bool battle = track == Track.Battle;
            float bpm = battle ? 112f : 84f;
            float beat = 60f / bpm;
            int bars = 8;
            float length = bars * 4 * beat;
            var b = new float[Mathf.CeilToInt(length * Synth.Rate)];

            // i–VI–III–VII in A minor for battle, I–vi–IV–V in C for the menu
            int[][] chords = battle
                ? new[] { new[] { 57, 60, 64 }, new[] { 53, 57, 60 }, new[] { 48, 52, 55 }, new[] { 55, 59, 62 } }
                : new[] { new[] { 60, 64, 67 }, new[] { 57, 60, 64 }, new[] { 53, 57, 60 }, new[] { 55, 59, 62 } };

            for (int bar = 0; bar < bars; bar++)
            {
                var ch = chords[bar % 4];
                float t0 = bar * 4 * beat;
                // pad
                foreach (int n in ch)
                {
                    float f = Synth.Midi(n);
                    Synth.Tone(b, t0, 4 * beat, Synth.Wave.Saw, f, f, 0.05f, 0.3f, 4 * beat, 0.08f, (uint)(n * 31 + bar));
                    Synth.Tone(b, t0, 4 * beat, Synth.Wave.Saw, f * 1.004f, f * 1.004f, 0.04f, 0.3f, 4 * beat, 0.08f, (uint)(n * 17 + bar));
                }
                // bass: root on every beat (battle) or every two beats (menu)
                float bf = Synth.Midi(ch[0] - 12);
                int bassHits = battle ? 4 : 2;
                for (int k = 0; k < bassHits; k++)
                    Synth.Tone(b, t0 + k * (4f / bassHits) * beat, beat * 0.9f, Synth.Wave.Triangle, bf, bf, 0.35f, 0.005f, beat * 0.5f);
                // arpeggio
                int steps = battle ? 8 : 4;
                for (int k = 0; k < steps; k++)
                {
                    int n = ch[k % 3] + 12 + (k >= steps / 2 ? 12 : 0) * (battle ? 0 : 1);
                    float f = Synth.Midi(n);
                    Synth.Tone(b, t0 + k * (4f / steps) * beat, beat * 0.45f, Synth.Wave.Triangle, f, f, battle ? 0.12f : 0.1f, 0.003f, beat * 0.18f);
                }
                // drums (battle only): kick on 1 and 3, snare on 2 and 4, hats on eighths
                if (battle)
                    for (int k = 0; k < 8; k++)
                    {
                        float t = t0 + k * 0.5f * beat;
                        if (k % 4 == 0) Synth.Tone(b, t, 0.2f, Synth.Wave.Sine, 140f, 45f, 0.6f, 0.002f, 0.08f);
                        if (k % 4 == 2) Synth.Tone(b, t, 0.18f, Synth.Wave.Noise, 1, 1, 0.22f, 0.002f, 0.06f, 0.5f, (uint)(k + bar * 8 + 3));
                        Synth.Tone(b, t, 0.05f, Synth.Wave.Noise, 1, 1, 0.06f, 0.001f, 0.015f, 0.95f, (uint)(k * 7 + bar + 1));
                    }
            }
            return Synth.Finish(b, 0.7f); // every note ends inside the loop, so it repeats without a seam
        }
    }
}
