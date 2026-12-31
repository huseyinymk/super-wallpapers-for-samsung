/*
 * Super Wallpapers for Samsung - brings Xiaomi's and Meizu's super wallpapers to Samsung Galaxy phones
 * Copyright (C) 2026 Hüseyin Yamakoğlu <huseyin@yamakoglu.com>
 *
 * This file is part of Super Wallpapers for Samsung.
 *
 * Super Wallpapers for Samsung is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Super Wallpapers for Samsung is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Super Wallpapers for Samsung.  If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.samsungsuperwallpapers.shim;

import android.app.AppComponentFactory;
import android.app.Service;
import android.app.WallpaperInfo;
import android.content.Intent;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

/**
 * Creates the maker's wallpaper when Android asks for Samsung's.
 *
 * One UI 8.5 covers every wallpaper on the Always On Display with a dark layer, except the one with this class name. So
 * the converter writes that name into the manifest, and the name of the maker's class into a file.
 */
public final class WallpaperFactory extends AppComponentFactory {
    static final String AOD_SERVICE = "com.samsung.android.wonderland.wallpaper.service.WonderLandWallpaperReloadedService";

    @Override
    public Service instantiateService(ClassLoader loader, String name, Intent intent)
            throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        return super.instantiateService(loader, classOf(name), intent);
    }

    /** The maker's class of a wallpaper in use. */
    static String classOf(WallpaperInfo info) {
        return classOf(info.getServiceName());
    }

    private static String classOf(String service) {
        if (!service.equals(AOD_SERVICE)) return service;
        try (InputStream file = WallpaperFactory.class.getClassLoader().getResourceAsStream("assets/wallpaper-service")) {
            return new BufferedReader(new InputStreamReader(file)).readLine();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
