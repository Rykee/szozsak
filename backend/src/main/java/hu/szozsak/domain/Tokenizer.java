package hu.szozsak.domain;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Splits text into Hungarian letters by longest match. A doubled multi-letter consonant is two
 * letters: "ssz" is sz+sz and "ddzs" is dzs+dzs. A '|' forces a split, so "pác|só" is p,á,c,s,ó.
 */
public final class Tokenizer {

	public static final char SPLIT = '|';

	private static final List<Letter> MULTI_CHAR_LONGEST_FIRST = List.of(
			Letter.DZS, Letter.CS, Letter.DZ, Letter.GY, Letter.LY, Letter.NY, Letter.SZ, Letter.TY, Letter.ZS);

	private Tokenizer() {
	}

	public static List<Letter> tokenize(String raw) {
		String s = normalize(raw);
		List<Letter> letters = new ArrayList<>();
		int i = 0;
		while (i < s.length()) {
			if (s.charAt(i) == SPLIT) {
				i++;
				continue;
			}
			Letter doubled = doubledAt(s, i);
			if (doubled != null) {
				letters.add(doubled);
				letters.add(doubled);
				i += doubled.text().length() + 1;
				continue;
			}
			Letter letter = letterAt(s, i);
			letters.add(letter);
			i += letter.text().length();
		}
		if (letters.isEmpty()) {
			throw new InvalidWordException("A szó üres.");
		}
		return List.copyOf(letters);
	}

	/** The inverse of {@link #tokenize} without splits: sz+sz is written "ssz", as in "asszony". */
	public static String spell(List<Letter> letters) {
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < letters.size(); i++) {
			Letter letter = letters.get(i);
			boolean doubled = letter.text().length() > 1 && i + 1 < letters.size() && letters.get(i + 1) == letter;
			if (doubled) {
				out.append(letter.text().charAt(0));
				i++;
			}
			out.append(letter.text());
		}
		return out.toString();
	}

	/** Lowercase, NFC, and the look-alikes õ ô to ő and ũ û to ű. Keeps '|'. */
	static String normalize(String raw) {
		String s = Normalizer.normalize(raw.strip().toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
		return s.replace('õ', 'ő').replace('ô', 'ő').replace('ũ', 'ű').replace('û', 'ű');
	}

	private static Letter doubledAt(String s, int i) {
		for (Letter letter : MULTI_CHAR_LONGEST_FIRST) {
			String text = letter.text();
			if (s.startsWith(text.charAt(0) + text, i)) {
				return letter;
			}
		}
		return null;
	}

	private static Letter letterAt(String s, int i) {
		for (Letter letter : MULTI_CHAR_LONGEST_FIRST) {
			if (s.startsWith(letter.text(), i)) {
				return letter;
			}
		}
		return Letter.fromText(s.substring(i, i + 1))
				.orElseThrow(() -> new InvalidWordException("Nem magyar betű: '" + s.charAt(i) + "'."));
	}
}
