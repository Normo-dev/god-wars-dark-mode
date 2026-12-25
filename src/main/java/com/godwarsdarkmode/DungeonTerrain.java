package com.godwarsdarkmode;

import java.util.IdentityHashMap;
import java.util.Map;
import static net.runelite.api.Constants.CHUNK_SIZE;
import static net.runelite.api.Constants.EXTENDED_SCENE_SIZE;
import static net.runelite.api.Constants.SCENE_SIZE;
import net.runelite.api.GameObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Model;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.SceneTileModel;
import net.runelite.api.SceneTilePaint;
import net.runelite.api.Tile;
import net.runelite.api.WallObject;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.ObjectID;

final class DungeonTerrain
{
	private static final int BORDER = (EXTENDED_SCENE_SIZE - SCENE_SIZE) / 2;

	// Static models can share colour arrays across placements and scene loads.
	private final Map<int[], int[]> litColours = new IdentityHashMap<>();
	private final Map<short[], short[]> unlitColours = new IdentityHashMap<>();

	synchronized void restoreScenery()
	{
		litColours.forEach((live, original) -> System.arraycopy(original, 0, live, 0, live.length));
		unlitColours.forEach((live, original) -> System.arraycopy(original, 0, live, 0, live.length));
		litColours.clear();
		unlitColours.clear();
	}

	private static boolean isDungeon(int region)
	{
		// Both columns of the dungeon, including the Ancient Prison to the south.
		return (region >= 11345 && region <= 11347) || (region >= 11601 && region <= 11603);
	}

	static boolean containsDungeon(Scene scene)
	{
		for (int region : scene.getMapRegions())
		{
			if (isDungeon(region))
			{
				return true;
			}
		}
		return false;
	}

	synchronized void shade(Scene scene, int strength, boolean hd)
	{
		restoreScenery();
		if (strength <= 0 || !containsDungeon(scene))
		{
			return;
		}

		// Instance templates only cover the normal scene. Outside instances,
		// include the extra terrain visible with extended GPU draw distances.
		int border = scene.isInstance() ? 0 : BORDER;
		Tile[][][] tiles = scene.isInstance() ? scene.getTiles() : scene.getExtendedTiles();
		for (int z = 0; z < tiles.length; z++)
		{
			for (int x = 0; x < tiles[z].length; x += CHUNK_SIZE)
			{
				for (int y = 0; y < tiles[z][x].length; y += CHUNK_SIZE)
				{
					// Each 8x8 chunk belongs to one source region, even after rotation.
					LocalPoint origin = LocalPoint.fromScene(x - border, y - border, scene);
					if (isDungeon(WorldPoint.fromLocalInstance(scene, origin, z).getRegionID()))
					{
						shadeChunk(tiles[z], x, y, strength, hd);
					}
				}
			}
		}
	}

	private void shadeChunk(Tile[][] plane, int x, int y, int strength, boolean hd)
	{
		for (int i = x; i < x + CHUNK_SIZE; i++)
		{
			for (int j = y; j < y + CHUNK_SIZE; j++)
			{
				Tile tile = plane[i][j];
				if (tile != null)
				{
					shadeTile(tile, strength, hd);
					if (tile.getBridge() != null)
					{
						shadeTile(tile.getBridge(), strength, hd);
					}
				}
			}
		}
	}

	private void shadeTile(Tile tile, int strength, boolean hd)
	{
		SceneTilePaint paint = tile.getSceneTilePaint();
		if (paint != null && paint.getTexture() == -1)
		{
			paint.setSwColor(grey(paint.getSwColor(), strength, hd));
			paint.setSeColor(grey(paint.getSeColor(), strength, hd));
			paint.setNwColor(grey(paint.getNwColor(), strength, hd));
			paint.setNeColor(grey(paint.getNeColor(), strength, hd));
		}

		SceneTileModel model = tile.getSceneTileModel();
		if (model != null)
		{
			int[] textures = model.getTriangleTextureId();
			int[] a = model.getTriangleColorA();
			int[] b = model.getTriangleColorB();
			int[] c = model.getTriangleColorC();
			for (int i = 0; i < a.length; i++)
			{
				// Textured faces store lighting multipliers instead of HSL.
				if (textures == null || textures[i] == -1)
				{
					a[i] = grey(a[i], strength, hd);
					b[i] = grey(b[i], strength, hd);
					c[i] = grey(c[i], strength, hd);
				}
			}
		}

		GroundObject ground = tile.getGroundObject();
		if (ground != null && isScenery(ground.getId()))
		{
			shadeModel(ground.getRenderable(), strength);
		}
		WallObject wall = tile.getWallObject();
		if (wall != null && isScenery(wall.getId()))
		{
			shadeModel(wall.getRenderable1(), strength);
			shadeModel(wall.getRenderable2(), strength);
		}
		GameObject[] objects = tile.getGameObjects();
		if (objects != null)
		{
			for (GameObject object : objects)
			{
				if (object != null && isScenery(object.getId()))
				{
					shadeModel(object.getRenderable(), strength);
				}
			}
		}
	}

	private static boolean isScenery(int id)
	{
		return (id >= ObjectID.GODWARS_1 && id <= ObjectID.GODWARS_1_CAVEWALLTOP_CORNER_INVERSE)
			|| (id >= ObjectID.GODWARS_2 && id <= ObjectID.GODWARS_2A_PILLAR)
			|| (id >= ObjectID.GODWARS_DUNGEON_ARCHITECTURE_WALL01 && id <= ObjectID.GODWARS_DUNGEON_ARCHITECTURE_BIGROCKS02)
			|| id == ObjectID.GODWARS_WALLKIT_TOP_COVER
			|| id == ObjectID.GODWARS_SMALL_SNOWDROPS;
	}

	private void shadeModel(Renderable renderable, int strength)
	{
		// Never ask dynamic objects or actors to build a model on the map thread.
		if (!(renderable instanceof Model))
		{
			return;
		}
		Model model = (Model) renderable;
		short[] textures = model.getFaceTextures();
		shadeFaces(model.getFaceColors1(), textures, strength);
		shadeFaces(model.getFaceColors2(), textures, strength);
		shadeFaces(model.getFaceColors3(), textures, strength);
		short[] unlit = model.getUnlitFaceColors();
		if (unlit != null && !unlitColours.containsKey(unlit))
		{
			unlitColours.put(unlit, unlit.clone());
			for (int i = 0; i < unlit.length; i++)
			{
				if (textures == null || textures[i] == -1)
				{
					unlit[i] = (short) grey(Short.toUnsignedInt(unlit[i]), strength);
				}
			}
		}
	}

	private void shadeFaces(int[] colours, short[] textures, int strength)
	{
		if (colours == null || litColours.containsKey(colours))
		{
			return;
		}
		litColours.put(colours, colours.clone());
		for (int i = 0; i < colours.length; i++)
		{
			if (textures == null || textures[i] == -1)
			{
				colours[i] = grey(colours[i], strength);
			}
		}
	}

	static int grey(int hsl, int strength)
	{
		// Scenery models do not pass through HD's terrain lighting stage.
		return grey(hsl, strength, false);
	}

	static int grey(int hsl, int strength, boolean hd)
	{
		// Leave hidden faces, saturated colours and shadows untouched.
		int light = hsl & 127;
		int saturation = (hsl >> 7) & 7;
		if (hsl < 0 || hsl > 65535 || light <= (hd ? 18 : 36) || saturation > 2 || strength <= 0)
		{
			return hsl;
		}

		// Compress the bright end of the ramp, retaining differences in lighting.
		int amount = Math.min(90, strength);
		int dimmed;
		if (hd)
		{
			// 117 HD scales flat blended terrain by 1.25 and caps it at 55.
			// Compress highlights below 44 before that step, keeping a slope
			// for snow detail. Ease in for low settings with blending disabled.
			int knee = 38 - (28 * amount + 50) / 100;
			int compressed = Math.max(18, knee + (light - knee) / 6);
			dimmed = Math.min(light, Math.max(light - 4 * amount, compressed));
		}
		else
		{
			dimmed = light - ((light - 36) * amount + 50) / 100;
		}
		int muted = (saturation * (100 - amount) + 50) / 100;
		return (hsl & 0xfc00) | (muted << 7) | dimmed;
	}
}
