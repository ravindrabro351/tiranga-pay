package com.tirangapay.smsgateway;
import java.util.regex.*;
final class CreditReview {
    private static final String NUMBER="([0-9]{1,12}(?:[.][0-9]{1,2})?)(?![0-9.,])";
    private static final Pattern AMT=Pattern.compile("(?i)(?:\\bcredited\\s+(?:for\\s+)?(?:INR|Rs[.]?|₹)\\s*"+NUMBER+"|(?:INR|Rs[.]?|₹)\\s*"+NUMBER+"\\s+received\\b)");
    private static final Pattern REF=Pattern.compile("(?i)\\b(?:UPI|UTR|Ref(?:erence)?\\s*ID)\\s*[:#]\\s*([0-9]{12})\\b");
    private static final Pattern REJECT=Pattern.compile("(?i)\\b(?:debit(?:ed)?|sent|otp|pin|password|pending|declined|failed|reversal|reversed|not|request|refund|cashback|will|may)\\b|one[- ]time");
    static String[] read(String s){
        if(s==null||s.length()>1500||REJECT.matcher(s).find())return null;
        Matcher a=AMT.matcher(s),r=REF.matcher(s);
        if(!a.find()||!r.find())return null;
        String ref=r.group(1),amt=a.group(1)!=null?a.group(1):a.group(2);
        if(a.find()||r.find()||ref.equals("000000000000"))return null;
        java.math.BigDecimal amount=new java.math.BigDecimal(amt);
        if(amount.signum()<=0)return null;
        return new String[]{ref,amount.setScale(2).toPlainString()};
    }
}
