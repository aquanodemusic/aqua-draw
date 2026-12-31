// The thin layer between AquaDraw (engine/Gmic.kt) and G'MIC, https://gmic.eu.
// One interpreter, used by one thread at a time; only progress and stop are called from elsewhere.
#include <jni.h>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <string>
#include <vector>
#include "gmic.h"
#ifdef _WIN32
static void setenv(const char *name, const char *value, int) { _putenv_s(name, value); }
#endif

namespace {
std::unique_ptr<gmic> engine;
float progress_ = -1;
bool stop_ = false;

struct Picture { std::vector<uint32_t> px; int w = 0, h = 0; };

inline float byte_(uint32_t p, int shift) { return (float)((p >> shift) & 255); }
inline uint32_t clamp_(float v) { return std::isnan(v) ? 0u : v <= 0 ? 0u : v >= 255 ? 255u : (uint32_t)(v + .5f); }

// [r] is where red lies in a pixel; blue lies at the other end, green and alpha never move. Pixels hold premultiplied colour.
void run(const char *command, const uint32_t *in, int w, int h, int r, Picture &out) {
  const int b = 16 - r; const size_t n = (size_t)w * h;
  gmic_list<float> images; gmic_list<char> names;
  images.assign(1); images[0].assign(w, h, 1, 4);
  float *d = images[0]._data;
  for (size_t i = 0; i < n; ++i) {
    const uint32_t p = in[i]; const float a = byte_(p, 24), k = a > 0 ? 255 / a : 0;
    d[i] = byte_(p, r) * k; d[i + n] = byte_(p, 8) * k; d[i + 2 * n] = byte_(p, b) * k; d[i + 3 * n] = a;
  }
  names.assign(1); names[0].assign(6, 1, 1, 1); std::memcpy(names[0]._data, "Layer", 6);
  stop_ = false; progress_ = -1;
  engine->run(command, images, names);
  if (!images._width || !images[0]._data) throw std::string("nothing came back");
  const gmic_image<float> &o = images[0];
  const int s = o._spectrum; const size_t m = (size_t)o._width * o._height;
  out.w = o._width; out.h = o._height; out.px.resize(m);
  const float *q = o._data; const float *cg = s >= 3 ? q + m * o._depth : q, *cb = s >= 3 ? q + 2 * m * o._depth : q;
  const float *ca = s == 2 ? q + m * o._depth : s >= 4 ? q + 3 * m * o._depth : nullptr;
  for (size_t i = 0; i < m; ++i) {
    const float a = ca ? (float)clamp_(ca[i]) : 255.f, k = a / 255;
    out.px[i] = clamp_((float)clamp_(q[i]) * k) << r | clamp_((float)clamp_(cg[i]) * k) << 8 | clamp_((float)clamp_(cb[i]) * k) << b | (uint32_t)a << 24;
  }
}
std::string open_(const char *commands, const char *home) {
  setenv("GMIC_PATH", home, 1); setenv("TMPDIR", home, 1); setenv("HOME", home, 1);
  try {
    engine.reset(); engine.reset(new gmic("", commands, false, &progress_, &stop_, 0.f));
    return "";
  } catch (gmic_exception &e) { engine.reset(); return e.what(); }
  catch (...) { engine.reset(); return "out of memory"; }
}
std::string safe(const char *command, const uint32_t *in, int w, int h, int r, Picture &out) {
  if (!engine) return "not ready";
  try { run(command, in, w, h, r, out); return ""; }
  catch (gmic_exception &e) { return *e.what() ? e.what() : "stopped"; }
  catch (std::string &e) { return e; }
  catch (...) { return "out of memory"; }
}
std::string bytes(JNIEnv *e, jbyteArray a) {
  std::string s(e->GetArrayLength(a), 0); e->GetByteArrayRegion(a, 0, s.size(), (jbyte *)&s[0]); return s;
}
}

extern "C" {
// "" if all is well, or else what is wrong
JNIEXPORT jbyteArray JNICALL Java_com_wavecurve_draw_engine_Gmic_open(JNIEnv *e, jclass, jbyteArray commands, jbyteArray home) {
  const std::string m = open_(bytes(e, commands).c_str(), bytes(e, home).c_str());
  jbyteArray r = e->NewByteArray(m.size()); e->SetByteArrayRegion(r, 0, m.size(), (const jbyte *)m.data()); return r;
}
// size: in: width, height, where red lies; out: width and height of what comes back. Returns pixels, or the bytes of a message.
JNIEXPORT jobject JNICALL Java_com_wavecurve_draw_engine_Gmic_run(JNIEnv *e, jclass, jbyteArray command, jintArray px, jintArray size) {
  jint s[3]; e->GetIntArrayRegion(size, 0, 3, s); Picture out; std::string m;
  {
    std::vector<uint32_t> in((size_t)s[0] * s[1]); e->GetIntArrayRegion(px, 0, in.size(), (jint *)in.data());
    m = safe(bytes(e, command).c_str(), in.data(), s[0], s[1], s[2], out);
  }
  if (m.empty()) {
    jintArray r = e->NewIntArray(out.px.size()); if (!r) return nullptr;
    e->SetIntArrayRegion(r, 0, out.px.size(), (const jint *)out.px.data()); s[0] = out.w; s[1] = out.h; e->SetIntArrayRegion(size, 0, 3, s); return r;
  }
  jbyteArray r = e->NewByteArray(m.size()); e->SetByteArrayRegion(r, 0, m.size(), (const jbyte *)m.data()); return r;
}
JNIEXPORT jfloat JNICALL Java_com_wavecurve_draw_engine_Gmic_progress(JNIEnv *, jclass) { return progress_; }
JNIEXPORT void JNICALL Java_com_wavecurve_draw_engine_Gmic_stop(JNIEnv *, jclass) { stop_ = true; }
}

#ifdef AQUA_CHECK
// Tries out filters on a computer, see check.py:  check commands.gmic home picture.rgba w h out.rgba "command"...
#include <chrono>
#include <cstdio>
int main(int c, char **v) {
  auto all = [](const char *p) { std::string s; if (FILE *f = fopen(p, "rb")) { char b[65536]; size_t n; while ((n = fread(b, 1, sizeof b, f)) > 0) s.append(b, n); fclose(f); } return s; };
  const std::string cmds = all(v[1]), pic = all(v[3]); const int w = atoi(v[4]), h = atoi(v[5]);
  auto t0 = std::chrono::steady_clock::now(); auto ms = [&] { return (int)std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now() - t0).count(); };
  std::string e = open_(cmds.c_str(), v[2]); printf("open %d ms %s\n", ms(), e.c_str());
  for (int i = 7; i < c; ++i) {
    Picture o; t0 = std::chrono::steady_clock::now(); e = safe(v[i], (const uint32_t *)pic.data(), w, h, 0, o);
    for (char &x : e) if (x == '\n') x = ' ';
    printf("%s\t%d\t%d\t%d\t%s\n", e.empty() ? "ok" : "bad", ms(), o.w, o.h, e.substr(0, 300).c_str()); fflush(stdout);
    if (e.empty()) if (FILE *f = fopen(v[6], "wb")) { fwrite(o.px.data(), 4, o.px.size(), f); fclose(f); }
  }
}
#endif
