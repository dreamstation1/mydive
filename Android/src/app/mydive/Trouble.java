package app.mydive;

/** Its words are shown to the owner, or to Claude when a step fails, as they are. */
class Trouble extends Exception {
    Trouble(String words) { super(words); }
}
