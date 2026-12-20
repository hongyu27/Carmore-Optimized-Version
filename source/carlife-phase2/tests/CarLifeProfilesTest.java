package com.carmore.carlife;

import java.util.Arrays;

public final class CarLifeProfilesTest {
    static final int[][] TABLE = {
        {768,432}, {768,448}, {832,480}, {848,480}, {1024,384}, {1024,576},
        {1024,608}, {1280,480}, {1280,720}, {1280,768}, {1920,720}, {1920,1080}, {1920,1140}
    };
    private static int checks;
    private static void check(boolean ok, String name) {
        checks++;
        if (!ok) throw new AssertionError(name);
    }
    private static void expect(int width, int height, int tier, int w, int h) {
        int[] p = CarLifeProfiles.choose(width, height, tier, TABLE);
        check(p[0] == w && p[1] == h, width + "x" + height + " tier " + tier + " chose " + Arrays.toString(p));
    }
    public static void main(String[] args) {
        for (int[] p : TABLE) {
            expect(p[0], p[1], 2, p[0], p[1]);
            check(p != CarLifeProfiles.choose(p[0], p[1], 2, TABLE), "shared array");
        }
        expect(1920,720,0,1024,384);
        expect(1920,720,1,1280,480);
        expect(1920,1080,1,1280,720);
        expect(2560,720,2,1920,720);
        expect(2560,720,0,1024,384);
        expect(1280,480,1,1280,480);
        expect(1024,384,1,1024,384);
        expect(1024,600,1,1024,608);
        expect(800,480,0,768,448);  // 13 px of bars versus 18 at 832x480.
        expect(1260,540,2,1280,480);
        expect(1440,720,2,1280,720);
        expect(1920,1080,0,848,480);
        check(CarLifeProfiles.choose(0,480,0,TABLE) == null, "wait for width");
        check(CarLifeProfiles.choose(1280,-1,0,TABLE) == null, "wait for height");
        check(CarLifeProfiles.choose(1024,600,0,new int[][]{null,{1},{0,52}}) == null, "bad table");
        int[] sizes = {240,320,384,432,480,540,576,600,640,720,768,800,960,1024,1080,1280,1440,1600,1920,2560,3840};
        for (int w : sizes) for (int h : sizes) for (int tier=0; tier<=2; tier++) {
            int[] pick = CarLifeProfiles.choose(w, h, tier, TABLE);
            boolean supported = false;
            for (int[] p : TABLE) supported |= Arrays.equals(p,pick);
            check(supported, "unlisted");
            int area = pick[0] * pick[1];
            check(tier == 2 || area <= (tier == 0 ? 420000 : 950000), "over budget");
        }
        System.out.println("CarLife profiles: " + checks + " checks passed");
    }
}
