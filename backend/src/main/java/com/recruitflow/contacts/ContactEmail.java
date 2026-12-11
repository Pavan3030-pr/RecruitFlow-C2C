package com.recruitflow.contacts;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

public final class ContactEmail {
    private ContactEmail(){}
    private static final Pattern LOCAL=Pattern.compile("[A-Za-z0-9!#$%&'*+/=?^_\u0060{|}~.-]+");
    private static final Pattern LABEL=Pattern.compile("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?");
    /** Conservative ASCII business mailbox syntax; no DNS probing or email inference. */
    public static Optional<String> canonical(String input){
        if(input==null||input.chars().anyMatch(Character::isISOControl))return Optional.empty();
        String email=input.trim();
        if(email.length()>254||email.chars().anyMatch(c->c<33||c>126))return Optional.empty();
        int at=email.indexOf('@');
        if(at<1||at>64||at!=email.lastIndexOf('@')||at==email.length()-1)return Optional.empty();
        String local=email.substring(0,at),domain=email.substring(at+1);
        if(!LOCAL.matcher(local).matches()||local.startsWith(".")||local.endsWith(".")||local.contains("..")||!domain.contains("."))return Optional.empty();
        for(String part:domain.split("\\.",-1))if(!LABEL.matcher(part).matches())return Optional.empty();
        return Optional.of(email.toLowerCase(Locale.ROOT));
    }
}
