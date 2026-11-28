package com.cloume.maps.common;

public class Constants {

    public static final String MQ_HOST = "127.0.0.1";
    public static final int MQ_PORT = 5672;
    public static final String MQ_USERNAME = "";
    public static final String MQ_PASSWORD = "";

    public static final String QUEUES_NAME = "PDA_message_";

    public static final String  ROUTING_KEY ="";

    public static final String EXCHANGE_NAME = "kanban.events";

    public final static String DIRECT = "direct";
    public final static String FANOUT = "fanout";

    public final static String TOPIC = "topic";

    public static final String SECRET = "";

    public static final String TOKEN = "";

    public static final class HTTP_SETTING{
        public static final String URL = "http://127.0.0.1";

        public static final String PARAM = "";

    }


    public static final class MESSAGE{
        public static final String TYPE = "flowMessage";
        public static final String MESSAGE_TYPE = "4";
        public static final String NOTIFY_CONFIG= "{\"responseNotification\":false}";

        public static final String AUDIO_PLAY_SCENE = "audioPlayScene"; //语音播报场景

    }

    public final static class Broadcast{
        public static final String SCAN_CODE_BROADCAST = "com.sunmi.scanner.ACTION_DATA_CODE_RECEIVED";
        public static final String OPEN_BROADCAST = "com.sunmi.scanner.OPEN_CAMERA";
        public static final String CLOSE_BROADCAST = "com.sunmi.scanner.CLOSE_CAMERA";
    }

    public final static class url{
        public static final String LEADING_END_URL = "http://127.0.0.1:8080/#/login";

        public static final String KANBAN_VIEWER = "http://127.0.0.1/kanbanViewer/#/login";

        public static final String LOCATION = "file:///android_asset/index.html";
        public static final String ERROR_INDEX = "file:///android_asset/error.html";
        public static final String LOAD_INDEX = "file:///android_asset/load.html";

    }

    public final static class password{
        public static final String VERIFY_PASSWORD= "";

    }

    public final static class VoicePlayConfig{
        public static final String VOICE_SWITCH = "status";
        public static final String VOICE_DICTIONARIES = "saved_key_value_list";

        public static final String FORMAT = "";
        public static final String FRONT_END_CHOOSE_AUDIO = "";

    }


}
