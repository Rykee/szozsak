package hu.szozsak.discord;

import hu.szozsak.domain.Feedback;
import hu.szozsak.domain.Game;
import hu.szozsak.domain.Mark;
import hu.szozsak.domain.Word;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.TexturePaint;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;
import javax.imageio.ImageIO;

/**
 * Draws a finished game for a Discord channel: the puzzle's number, the player's picture, and the colours of
 * their guesses. It is given the marks and never the letters, so the image cannot give the word away.
 */
final class ResultImage {

	private static final int WIDTH = 1280;
	private static final int HEIGHT = 700;
	private static final int AVATAR = 300;
	private static final int TILE = 60;
	private static final int GAP = 4;

	// The colours of activity/src/style.css.
	private static final Color BACKGROUND = new Color(0x181f1c);
	private static final Color TEXT = new Color(0xf1f1f3);
	private static final Color OUTLINE = new Color(0x34403b);
	private static final Color GREEN = new Color(0x3c9f6a);
	private static final Color YELLOW = new Color(0xd6a23a);
	private static final Color GREY = new Color(0x4c5551);

	private ResultImage() {
	}

	/** The image as a PNG. Without an avatar its circle stays plain. */
	static byte[] png(int puzzleNumber, List<Feedback> guesses, Optional<BufferedImage> avatar) {
		var image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = image.createGraphics();
		try {
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.setColor(BACKGROUND);
			g.fillRect(0, 0, WIDTH, HEIGHT);
			drawTitle(g, "Szózsák #" + puzzleNumber);
			g.setColor(OUTLINE);
			g.setStroke(new BasicStroke(3));
			g.draw(new RoundRectangle2D.Float(236, 170, 808, 460, 60, 60));
			drawAvatar(g, avatar, 310, 250);
			drawBoard(g, guesses, 664, 400 - (Game.MAX_ATTEMPTS * (TILE + GAP) - GAP) / 2);
		} finally {
			g.dispose();
		}
		var out = new ByteArrayOutputStream();
		try {
			ImageIO.write(image, "png", out);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return out.toByteArray();
	}

	private static void drawTitle(Graphics2D g, String title) {
		g.setColor(TEXT);
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 40));
		g.drawString(title, (WIDTH - g.getFontMetrics().stringWidth(title)) / 2, 105);
	}

	private static void drawAvatar(Graphics2D g, Optional<BufferedImage> avatar, int x, int y) {
		var circle = new Ellipse2D.Float(x, y, AVATAR, AVATAR);
		g.setColor(OUTLINE);
		g.fill(circle);
		// Painted as a texture, since a clipped image gets a jagged edge.
		avatar.ifPresent(picture -> {
			g.setPaint(new TexturePaint(picture, new Rectangle(x, y, AVATAR, AVATAR)));
			g.fill(circle);
		});
	}

	private static void drawBoard(Graphics2D g, List<Feedback> guesses, int x, int y) {
		for (int row = 0; row < Game.MAX_ATTEMPTS; row++) {
			for (int column = 0; column < Word.LENGTH; column++) {
				int left = x + column * (TILE + GAP);
				int top = y + row * (TILE + GAP);
				if (row < guesses.size()) {
					g.setColor(color(guesses.get(row).marks().get(column)));
					g.fillRect(left, top, TILE, TILE);
				} else {
					g.setColor(OUTLINE);
					g.drawRect(left + 1, top + 1, TILE - 3, TILE - 3);
				}
			}
		}
	}

	private static Color color(Mark mark) {
		return switch (mark) {
			case GREEN -> GREEN;
			case YELLOW -> YELLOW;
			case GREY -> GREY;
		};
	}
}
