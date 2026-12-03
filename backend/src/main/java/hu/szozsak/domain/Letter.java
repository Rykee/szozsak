package hu.szozsak.domain;

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The 44 letters of the Hungarian alphabet. Digraphs and the trigraph dzs are single letters. */
public enum Letter {
	A("a"), AA("á"), B("b"), C("c"), CS("cs"), D("d"), DZ("dz"), DZS("dzs"),
	E("e"), EE("é"), F("f"), G("g"), GY("gy"), H("h"), I("i"), II("í"),
	J("j"), K("k"), L("l"), LY("ly"), M("m"), N("n"), NY("ny"), O("o"),
	OO("ó"), OE("ö"), OEE("ő"), P("p"), Q("q"), R("r"), S("s"), SZ("sz"),
	T("t"), TY("ty"), U("u"), UU("ú"), UE("ü"), UEE("ű"), V("v"), W("w"),
	X("x"), Y("y"), Z("z"), ZS("zs");

	private static final Map<String, Letter> BY_TEXT =
			Arrays.stream(values()).collect(Collectors.toUnmodifiableMap(Letter::text, Function.identity()));

	private final String text;

	Letter(String text) {
		this.text = text;
	}

	/** Lowercase spelling, for example "sz". */
	public String text() {
		return text;
	}

	public static Optional<Letter> fromText(String text) {
		return Optional.ofNullable(BY_TEXT.get(text));
	}
}
