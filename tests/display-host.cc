// The real Android socket handler, with no Surface attached. It acknowledges
// each frame as it would while the app is in the background.
#include "../native/screen.cc"
extern "C" void*display_host(void*s){
    S[0].W=1080; S[0].H=2340; S[0].HZ=60; S[0].DPI=440;
    return serve(s);
}
