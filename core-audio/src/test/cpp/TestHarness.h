#pragma once
// Arnés mínimo para tests nativos en el PC (sin dependencias). Ver tools/run_native_tests.sh.
#include <cmath>
#include <cstdio>
#include <functional>
#include <string>
#include <vector>

namespace test {

struct Case {
    const char* name;
    std::function<void()> fn;
};

inline std::vector<Case>& registry() {
    static std::vector<Case> cases;
    return cases;
}

inline int& failures() {
    static int count = 0;
    return count;
}

struct Register {
    Register(const char* name, std::function<void()> fn) { registry().push_back({name, std::move(fn)}); }
};

}  // namespace test

#define TEST_CASE(id, name) \
    static void id(); \
    static test::Register id##_reg(name, id); \
    static void id()

#define CHECK(cond) \
    do { \
        if (!(cond)) { \
            std::printf("    FALLO %s:%d: %s\n", __FILE__, __LINE__, #cond); \
            ++test::failures(); \
        } \
    } while (0)

#define CHECK_NEAR(a, b, tol) \
    do { \
        const double va = (a), vb = (b); \
        if (std::fabs(va - vb) > (tol)) { \
            std::printf("    FALLO %s:%d: %s = %.6f, esperado %.6f (tolerancia %g)\n", __FILE__, __LINE__, #a, va, vb, (double)(tol)); \
            ++test::failures(); \
        } \
    } while (0)
