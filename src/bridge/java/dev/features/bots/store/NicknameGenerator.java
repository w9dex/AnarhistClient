package dev.features.bots.store;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

public final class NicknameGenerator {
    public static final int MIN_LENGTH = 3;
    public static final int MAX_LENGTH = 16;

    private static String formatTwoDigits(int number) {
       return number < 10 ? "0" + number : String.valueOf(number);
    }

    private static String applyLeetVariants(String nickname, ThreadLocalRandom random) {
       String variant = nickname;
       if (random.nextInt(3) == 0) {
          variant = variant.replace("a", "4").replace("A", "4");
       }

       if (random.nextInt(3) == 0) {
          variant = variant.replace("o", "0").replace("O", "0");
       }

       if (random.nextInt(4) == 0) {
          variant = variant.replace("t", "7").replace("T", "7");
       }

       if (random.nextInt(4) == 0) {
          variant = variant.replace("b", "6").replace("B", "6");
       }

       if (random.nextInt(3) == 0) {
          variant = variant.replace("i", "1").replace("I", "1");
       }

       if (random.nextInt(4) == 0) {
          variant = variant.replace("e", "3").replace("E", "3");
       }

       if (random.nextInt(4) == 0) {
          variant = variant + pickWord(new String[]{"x", "z", "q", "ly", "io", "v2", "xd", "yt", "tv", "99"}, random);
       }

       return variant;
    }

    public static String generate(Predicate<String> acceptNickname) {
       ThreadLocalRandom random = ThreadLocalRandom.current();

       for (int attempt = 0; attempt < 160; attempt++) {
          String candidateNickname = sanitize(generateCandidate(random));
          if (candidateNickname.length() >= 3
             && candidateNickname.length() <= 16
             && (acceptNickname == null || acceptNickname.test(candidateNickname))) {
             return candidateNickname;
          }
       }

       return sanitize("u" + Long.toString(System.nanoTime(), 36));
    }

    private static String capitalizeFirst(String text) {
       return text.isEmpty()
          ? text
          : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static String generateCandidate(ThreadLocalRandom random) {
       String[] adjectives = new String[]{
          "calm",
          "vivid",
          "lunar",
          "solar",
          "neon",
          "hazel",
          "ivory",
          "velvet",
          "urban",
          "quiet",
          "rapid",
          "mellow",
          "pixel",
          "fresh",
          "silver",
          "cloudy",
          "faded",
          "midnight",
          "winter",
          "golden",
          "amber",
          "crimson",
          "frost",
          "ember",
          "dusk",
          "dawn",
          "misty",
          "stormy",
          "azure",
          "jade",
          "scarlet",
          "cobalt",
          "onyx",
          "pearl",
          "ashen",
          "bronze",
          "coral",
          "dim",
          "electric",
          "feral",
          "glassy",
          "hollow",
          "icy",
          "jolly",
          "keen",
          "lush",
          "muted",
          "nimble",
          "obscure",
          "plush",
          "rustic",
          "shadow",
          "tidal",
          "umber",
          "wild"
       };
       String[] names = new String[]{
          "kairo",
          "mavik",
          "eliro",
          "niven",
          "sairo",
          "vailo",
          "renzo",
          "laiko",
          "tavin",
          "orlen",
          "zayro",
          "miran",
          "keiro",
          "dario",
          "riven",
          "nairo",
          "arven",
          "lumen",
          "vion",
          "ayden",
          "nikko",
          "rowan",
          "caelan",
          "dorian",
          "evren",
          "faelan",
          "galen",
          "haven",
          "ivar",
          "jaxon",
          "kelvin",
          "loras",
          "maren",
          "nolan",
          "osric",
          "perrin",
          "quen",
          "ronan",
          "soren",
          "taron",
          "ulric",
          "varen",
          "wystan",
          "xander",
          "yoren",
          "zoran",
          "brennan",
          "corin",
          "derek",
          "emrys",
          "IIoner",
          "jaguars",
          "piona",
          "toper",
          "dane4ka",
          "danechka",
          "2be",
          "4real",
          "opium",
          "madk1d",
          "madkid",
          "scally",
          "temni_drun",
          "temni_princ",
          "9mice",
          "kaiangel",
          "akvi4",
          "fanakvi4a",
          "akv1ch",
          "fonix",
          "f0nix",
          "swityfox",
          "swiffox"
       };
       String[] nouns = new String[]{
          "rift",
          "byte",
          "shade",
          "crest",
          "drift",
          "pulse",
          "spark",
          "trace",
          "field",
          "stone",
          "wave",
          "bloom",
          "frame",
          "scope",
          "route",
          "glow",
          "dash",
          "shift",
          "vibe",
          "orbit",
          "sector",
          "signal",
          "ridge",
          "vault",
          "spire",
          "gulf",
          "cove",
          "ember",
          "flare",
          "grove",
          "haze",
          "jolt",
          "knoll",
          "lance",
          "mist",
          "node",
          "peak",
          "quartz",
          "reef",
          "slate",
          "trail",
          "verge",
          "wisp",
          "zenith",
          "arc",
          "beam",
          "core",
          "den",
          "edge",
          "forge",
          "lunar",
          "labymod"
       };
       String separator = random.nextInt(4) == 0 ? "_" : "";
       int year = random.nextInt(1998, 2013);
       int day = random.nextInt(1, 29);
       int month = random.nextInt(1, 13);
       int threeDigitSuffix = random.nextInt(100, 1000);
       int fourDigitSuffix = random.nextInt(1000, 10000);
       int format = random.nextInt(12);

       String candidateNickname = switch (format) {
          case 0 -> capitalizeFirst(pickWord(adjectives, random))
             + capitalizeFirst(pickWord(nouns, random))
             + threeDigitSuffix;
          case 1 -> capitalizeFirst(pickWord(names, random))
             + separator
             + capitalizeFirst(pickWord(nouns, random))
             + day;
          case 2 -> applyLeetVariants(pickWord(names, random), random) + fourDigitSuffix;
          case 3 -> capitalizeFirst(pickWord(nouns, random))
             + separator
             + applyLeetVariants(pickWord(names, random), random)
             + threeDigitSuffix;
          case 4 -> applyLeetVariants(pickWord(adjectives, random), random)
             + "_"
             + month
             + day;
          case 5 -> capitalizeFirst(pickWord(names, random)) + fourDigitSuffix;
          case 6 -> applyLeetVariants(pickWord(nouns, random), random)
             + capitalizeFirst(pickWord(names, random))
             + year % 100;
          case 7 -> capitalizeFirst(pickWord(adjectives, random))
             + random.nextInt(10)
             + capitalizeFirst(pickWord(names, random));
          case 8 -> pickWord(names, random) + "_" + year % 100 + formatTwoDigits(day);
          case 9 -> capitalizeFirst(pickWord(adjectives, random))
             + capitalizeFirst(pickWord(names, random))
             + threeDigitSuffix;
          case 10 -> applyLeetVariants(pickWord(names, random), random)
             + separator
             + capitalizeFirst(pickWord(nouns, random))
             + threeDigitSuffix;
          default -> applyLeetVariants(pickWord(adjectives, random), random)
             + capitalizeFirst(pickWord(nouns, random))
             + (random.nextInt(2) == 0 ? "" : threeDigitSuffix + "");
       };
       return random.nextInt(4) == 0 ? lowercaseFirst(candidateNickname) : candidateNickname;
    }

    private NicknameGenerator() {
    }

    private static String pickWord(String[] words, ThreadLocalRandom random) {
       return words[random.nextInt(words.length)];
    }

    private static String lowercaseFirst(String text) {
       return text.isEmpty()
          ? text
          : Character.toLowerCase(text.charAt(0)) + text.substring(1);
    }

    public static String generate() {
       return generate((Predicate<String>)null);
    }

    private static String sanitize(String nickname) {
       StringBuilder sanitizedNickname = new StringBuilder(nickname.replaceAll("[^A-Za-z0-9_]", ""));
       if (sanitizedNickname.length() > 16) {
          sanitizedNickname = new StringBuilder(sanitizedNickname.substring(0, 16));
       }

       while (sanitizedNickname.length() < 3) {
          sanitizedNickname.append("7");
       }

       return sanitizedNickname.toString();
    }
}
