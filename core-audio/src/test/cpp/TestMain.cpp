#include "TestHarness.h"

int main() {
    int failedCases = 0;
    for (const auto& c : test::registry()) {
        const int before = test::failures();
        c.fn();
        const bool ok = test::failures() == before;
        if (!ok) ++failedCases;
        std::printf("%s %s\n", ok ? "OK   " : "FALLO", c.name);
    }
    std::printf("\n%zu pruebas, %d fallidas\n", test::registry().size(), failedCases);
    return failedCases == 0 ? 0 : 1;
}
