-- Your land, as Roblox terrain. Made by RBI Terrain, by Maddie/Matta (E_DX). MIT licence; yours to change.
--
-- In Roblox Studio, with this model in Workspace, paste this into the command bar and press Enter:
--     require(workspace["RBI Terrain"]).build()
-- To clear it again:
--     workspace.Terrain:Clear()
-- Once it's built you can delete the model: the terrain stays in your place.

local land = {}

local VOXEL = 4
local CHUNK = 32

local function settings_(model)
	local o = {}
	for name, value in model:GetAttributes() do o[name] = value end
	return o
end

local KINDS = {
	[0] = Enum.Material.Grass, [1] = Enum.Material.Water, [2] = Enum.Material.LeafyGrass, [3] = Enum.Material.Ground,
	[4] = Enum.Material.Pavement, [5] = Enum.Material.Concrete, [6] = Enum.Material.Grass, [7] = Enum.Material.Sand,
	[8] = Enum.Material.Rock, [9] = Enum.Material.Mud, [10] = Enum.Material.LeafyGrass, [11] = Enum.Material.Asphalt,
	[12] = Enum.Material.Concrete, [13] = Enum.Material.Ground, [14] = Enum.Material.Ground, [15] = Enum.Material.Grass,
	[16] = Enum.Material.Snow,
}

-- Two letters a number, 90 kinds of letter: text that's safe anywhere.
local function read(model)
	local parts = {}
	for i = 1, settings_(model).Parts do parts[i] = model["Land" .. i].Value end
	local all = table.concat(parts)
	local out = table.create(#all // 2)
	for i = 1, #all, 2 do
		local a, b = string.byte(all, i, i + 1)
		out[(i + 1) // 2] = (if a > 92 then a - 36 else a - 35) * 90 + (if b > 92 then b - 36 else b - 35)
	end
	return out
end

function land.build(model)
	model = model or script
	local s = settings_(model)
	local w, h = s.Width, s.Height
	local data = read(model)
	local cells = w * h
	assert(#data == cells * 2, "this model has lost some of its land")
	local studs = s.StudsAcross / w -- between two heights
	local nx, nz = math.ceil(w * studs / VOXEL), math.ceil(h * studs / VOXEL)
	local function height(x, z)
		x, z = math.clamp(x, 0, w - 1), math.clamp(z, 0, h - 1)
		local x0, z0 = math.floor(x), math.floor(z)
		local x1, z1 = math.min(w - 1, x0 + 1), math.min(h - 1, z0 + 1)
		local fx, fz = x - x0, z - z0
		local a, b = data[z0 * w + x0 + 1], data[z0 * w + x1 + 1]
		local c, d = data[z1 * w + x0 + 1], data[z1 * w + x1 + 1]
		return ((a + (b - a) * fx) * (1 - fz) + (c + (d - c) * fx) * fz) / 8099 * s.StudsTall
	end
	local terrain = workspace.Terrain
	local floor = -CHUNK * VOXEL / 2
	for cz = 0, nz - 1, CHUNK do
		for cx = 0, nx - 1, CHUNK do
			local sx, sz = math.min(CHUNK, nx - cx), math.min(CHUNK, nz - cz)
			local tops, kinds, most = {}, {}, 0
			for x = 1, sx do
				tops[x], kinds[x] = {}, {}
				for z = 1, sz do
					local gx, gz = (cx + x - 0.5) * VOXEL / studs - 0.5, (cz + z - 0.5) * VOXEL / studs - 0.5
					local k = data[cells + math.clamp(math.round(gz), 0, h - 1) * w + math.clamp(math.round(gx), 0, w - 1) + 1]
					-- water lies flat, so it isn't smoothed into its banks
					tops[x][z] = if k == 1 then data[math.clamp(math.round(gz), 0, h - 1) * w + math.clamp(math.round(gx), 0, w - 1) + 1] / 8099 * s.StudsTall else height(gx, gz)
					kinds[x][z] = k
					most = math.max(most, tops[x][z])
				end
			end
			local sy = math.ceil((most - floor) / VOXEL) + 1
			local materials, full = table.create(sx), table.create(sx)
			for x = 1, sx do
				materials[x], full[x] = table.create(sy), table.create(sy)
				for y = 1, sy do
					materials[x][y], full[x][y] = table.create(sz), table.create(sz)
					local bottom = floor + (y - 1) * VOXEL
					for z = 1, sz do
						local top, k = tops[x][z], kinds[x][z]
						local part = math.clamp((top - bottom) / VOXEL, 0, 1)
						local m = Enum.Material.Air
						if part > 0 then
							if k == 1 then
								m = if bottom < top - 3 * VOXEL then Enum.Material.Sand else Enum.Material.Water
							else
								m = if bottom < top - 3 * VOXEL then Enum.Material.Rock else KINDS[k] or Enum.Material.Grass
							end
						end
						materials[x][y][z], full[x][y][z] = m, part
					end
				end
			end
			local from = Vector3.new((cx - nx / 2) * VOXEL, floor, (cz - nz / 2) * VOXEL)
			local region = Region3.new(from, from + Vector3.new(sx, sy, sz) * VOXEL):ExpandToGrid(VOXEL)
			terrain:WriteVoxels(region, VOXEL, materials, full)
		end
		task.wait()
	end
	print("RBI Terrain: built " .. nx * VOXEL .. " by " .. nz * VOXEL .. " studs")
end

return land
