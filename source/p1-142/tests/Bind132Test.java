package com.carmore.p1;

public class Bind132Test {
    private static final int[] PORTS={7240,8240,9240,9241,9242,9340};
    private static final String[] NAMES={"Cmd","Video","Media","TTS","VR","Touch"};
    public static void main(String[] args) {
        for (int first=0;first<6;first++) {
            Bind132 b=new Bind132();
            assert !b.failed("Cmd",4);
            assert !b.failed("PRIVATE",4);
            b.result(1234,false);
            for(int j=0;j<6;j++){
                int k=(first+j)%6;
                b.result(PORTS[k],false);
                assert !b.failed(NAMES[k],5);
                assert b.failed(NAMES[k],4)==(j==5);
                assert !b.failed(NAMES[k],4);
            }
            assert b.allFailed();
            b.result(9340,true);
            assert !b.allFailed();
            b.result(9340,false);
            assert !b.allFailed();
        }
        for (int k=0;k<6;k++) {
            Bind132 b=new Bind132();
            for (int i=0;i<6;i++){
                b.result(PORTS[i],i==k);
                assert !b.failed(NAMES[i],4);
            }
            assert !b.allFailed();
        }
        System.out.println("PASS all channel orders, duplicate, partial, stale stage and recovery guards");
    }
}
