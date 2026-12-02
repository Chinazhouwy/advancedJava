package com.advancedjava.concurrency.threadpool;

import java.util.Timer;
import java.util.concurrent.Executors;

public class MannelPool {

    public static void main(String[] args) {
        Executors.newCachedThreadPool().shutdown();
        Timer timer = new Timer();
        timer.cancel();
        timer.purge();
    }

}
