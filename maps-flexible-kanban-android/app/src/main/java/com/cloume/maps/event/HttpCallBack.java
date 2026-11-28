package com.cloume.maps.event;

public interface HttpCallBack {
    //链接成功执行的方法
    void onFailure(int code, String message);//方法参数用int数据类型，相当于是一个标识

    //链接失败执行的方法
    void onResponse(String result);//方法参数根据个人需求写，可以是字符串，也可以是输入流
}
