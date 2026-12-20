package com.aliothmoon.maafw;

// App-private connection holder. No commands, network endpoints or credentials cross this API.
interface IDirectSession {
    int ownerPid() = 1;
    IBinder current() = 2;
    boolean hold(IBinder service, IBinder client) = 3;
    boolean isVisible() = 4;
}
