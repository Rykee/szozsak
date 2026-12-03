package hu.szozsak.leaderboard;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * A leaderboard as one player sees it: the top places, and the player's own row when it is below them.
 * Places are competition ranking, as in a match: players tied share a place and the next one skips (1, 1, 3).
 */
public record Standings<E>(List<E> entries, E you) {

	public static final int TOP = 20;

	/**
	 * Places each row of {@code sorted}, which is already in board order, keeps the first {@link #TOP},
	 * and adds the caller's row when it is not among them.
	 */
	public static <T, E> Standings<E> of(List<T> sorted, BiPredicate<T, T> tied, Predicate<T> isCaller,
			BiFunction<T, Integer, E> entry) {
		var entries = new ArrayList<E>();
		E you = null;
		int place = 0;
		for (int i = 0; i < sorted.size(); i++) {
			T row = sorted.get(i);
			if (i == 0 || !tied.test(sorted.get(i - 1), row)) {
				place = i + 1;
			}
			if (i < TOP) {
				entries.add(entry.apply(row, place));
			} else if (isCaller.test(row)) {
				you = entry.apply(row, place);
			}
		}
		return new Standings<>(List.copyOf(entries), you);
	}
}
