package com.satisfactorycopilot.gamedata;

/** Le fichier de données du jeu ne respecte pas le format attendu. */
public class GameDataFormatException extends RuntimeException {

    public GameDataFormatException(String message) {
        super(message);
    }

    public GameDataFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
