package com.nicostream.demo;
interface PrivateStore {
    String read(String key)throws Exception;
    void write(String key,String value)throws Exception;
    void remove(String key)throws Exception;
}
