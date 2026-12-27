package com.jmreader.app;

import java.util.ArrayList;
import java.util.List;

/** 章节信息与图片列表。 */
public class Chapter {
    public String id = "";
    public String name = "";
    public String seriesId = "0";
    public int sort = 1;
    public String scrambleId = "";
    public String imageDomain = "";
    public List<String> images = new ArrayList<String>();
}
