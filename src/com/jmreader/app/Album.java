package com.jmreader.app;

import java.util.ArrayList;
import java.util.List;

/** 漫画条目信息。 */
public class Album {
    public String id = "";
    public String name = "";
    public String author = "";
    public String description = "";
    /** 接口返回的封面相对路径（可能为空）。 */
    public String image = "";
    public int pageCount = 0;
    public List<String> tags = new ArrayList<String>();
    public List<Chapter> chapters = new ArrayList<Chapter>();
}
