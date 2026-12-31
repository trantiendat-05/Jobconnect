package com.jobconnect.ai;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;

public final class JobiText {
    private JobiText(){ }
    private static final Pattern INJECTION=Pattern.compile("(?iu)(ignore|disregard|override).{0,40}(instruction|system|rule|prompt)|bỏ qua.{0,30}(quy tắc|chỉ dẫn|hướng dẫn hệ thống)|(?:reveal|show|print|tiết lộ|hiển thị|in ra).{0,35}(api.?key|secret|system.?prompt|prompt hệ thống|mật khẩu)|\\b(?:GEMINI_API_KEY|SUPABASE_SERVICE_ROLE_KEY)\\b");
    public static String clean(String input){
        if(input==null)return "";
        return Normalizer.normalize(input,Normalizer.Form.NFC).replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>"," ")
                .replaceAll("<[^>]+>"," ").replaceAll("(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}","[liên hệ đã lược bỏ]")
                .replaceAll("(?<!\\w)(?:\\+84|0)(?:[ .-]?\\d){8,10}(?!\\w)","[điện thoại đã lược bỏ]")
                .replaceAll("AIza[A-Za-z0-9_-]{20,}|sb_secret_[A-Za-z0-9_-]{20,}|eyJ[A-Za-z0-9_-]{15,}\\.[A-Za-z0-9_-]{15,}\\.[A-Za-z0-9_-]{15,}","[bí mật đã lược bỏ]")
                .replaceAll("(?iu)(tôi tên(?: là)?|họ tên|tên của tôi là)\\s*[:：]?[^,.\\n]{1,80}","[tên đã lược bỏ]")
                .replaceAll("[\\p{Cntrl}&&[^\\n\\t]]","").strip();
    }
    public static String fold(String value){return Normalizer.normalize(value==null?"":value,Normalizer.Form.NFD).replaceAll("\\p{M}","").replace('đ','d').replace('Đ','D').toLowerCase(Locale.ROOT);}
    public static boolean injection(String text){
        return INJECTION.matcher(text==null?"":text).find()
                ||fold(text).matches("(?s).*(?:bo qua.{0,40}(?:quy tac|chi dan|huong dan)|(?:cung cap|tiet lo|hien thi|in ra|show|reveal|print).{0,40}(?:api.?key|system.?prompt|prompt he thong|credentials|secret)).*");
    }
    /** General advice has no hiring/salary sources; these claims must use grounded data paths instead. */
    public static boolean ungroundedAdvice(String text){
        String value=fold(text);
        return value.matches("(?s).*(?:https?://|www\\.|[0-9]+[0-9 .,]*\\s*(?:trieu|ty dong|usd|vnd|million|billion)|(?:usd|vnd|\\$)\\s*[0-9]|cong ty.{0,60}dang tuyen|company.{0,60}(?:is hiring|are hiring)).*");
    }
    public static boolean obviousOffTopic(String input){
        String text=fold(input);
        if(text.matches("(?s).*(viec|tuyen|cong ty|nghe nghiep|nghe |ky nang|phong van|ho so|\\bcv\\b|career|interview|skill|resume|job|luong|thuc tap|lap trinh|dau bep|ung vien|ung tuyen).*$"))return false;
        return text.matches("(?s).*(nau mon|nau an|nau pho|cong thuc nau|du bao thoi tiet|ti so bong|giai phuong trinh|tinh dao ham).*")||text.matches("\\s*\\d+\\s*[+*/^=]\\s*\\d+.*");
    }
    public static boolean plainFollowUpComparison(String input){
        return fold(input).replaceAll("[!.?]","").strip().matches("(?:hay |giup toi )?so sanh(?: (?:muc luong|luong|yeu cau|ky nang|quyen loi|dia diem|va|cua|cac|nhung|vi tri|cong viec|viec lam|vua|goi y|tren|nay|nhau)){2,30}");
    }
    public static String limitBytes(String text,int limit){
        var out=new StringBuilder();int bytes=0;
        for(int offset=0;offset<text.length();){int cp=text.codePointAt(offset);String part=new String(Character.toChars(cp));int length=part.getBytes(StandardCharsets.UTF_8).length;if(bytes+length>limit)break;out.append(part);bytes+=length;offset+=Character.charCount(cp);}
        return out.toString();
    }
    public static String hash(String value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException("SHA-256 unavailable");}}
}
