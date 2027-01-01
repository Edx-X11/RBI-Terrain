# Gives the ground something to stand on when the game starts. Made by RBI Terrain; yours to change.
extends Node3D

func _ready() -> void:
	for part in find_children("*", "MeshInstance3D", true, false):
		(part as MeshInstance3D).create_trimesh_collision()
