package hu.szozsak.domain;

public enum Mark {
	/** Right letter, right position. */
	GREEN,
	/** The letter is in the answer at another position, and an unmatched copy is left. */
	YELLOW,
	/** No unmatched copy of the letter is left in the answer. */
	GREY
}
