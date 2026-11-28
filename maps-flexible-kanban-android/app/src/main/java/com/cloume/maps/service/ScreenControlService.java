package com.cloume.maps.service;

import android.app.Activity;

public class ScreenControlService {
    private Activity activity;

    public ScreenControlService(Activity activity){
        if (activity == null) {
            throw new IllegalArgumentException("Activity cannot be null!");
        }
        this.activity = activity;
    }



}
