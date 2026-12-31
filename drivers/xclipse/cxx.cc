// Additional no-exception C++ runtime entry points used by ACO/addrlib.
#include <cstdlib>
#include <new>
void *operator new(std::size_t n, const std::nothrow_t &) noexcept { return malloc(n ? n : 1); }
namespace std { void __throw_invalid_argument(const char *) { abort(); } }
extern "C" void __cxa_pure_virtual() { abort(); }
