#!/usr/bin/env bash
# Generates the sample images and videos served by server.py into ./media (needs ffmpeg 6 or newer).
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p media/hls

render() { ffmpeg -loglevel error -y "$@"; }

# Photos in landscape, portrait and square shapes.
render -f lavfi -i "gradients=s=1600x1000:c0=0x1d3557:c1=0xe63946:c2=0xf1faee:n=3:seed=1" -frames:v 1 media/photo1.jpg
render -f lavfi -i "gradients=s=1000x1400:c0=0x264653:c1=0x2a9d8f:c2=0xe9c46a:n=3:seed=2" -frames:v 1 media/photo2.jpg
render -f lavfi -i "mandelbrot=s=1200x900" -frames:v 1 media/photo3.jpg
render -f lavfi -i "sierpinski=s=1200x1200:seed=3" -frames:v 1 media/photo4.jpg
render -f lavfi -i "gradients=s=1200x800:c0=0xff006e:c1=0x8338ec:c2=0x3a86ff:n=3:seed=4" -frames:v 1 media/photo5.jpg
render -f lavfi -i "gradients=s=1200x900:c0=0xffbe0b:c1=0xfb5607:c2=0x3a0ca3:n=3:seed=6" -frames:v 1 media/photo6.jpg
render -f lavfi -i "gradients=s=1200x1500:c0=0x606c38:c1=0xfefae0:c2=0xbc6c25:n=3:seed=5" -frames:v 1 media/photo7.jpg
render -f lavfi -i "testsrc2=s=1280x720" -frames:v 1 media/photo8.jpg

# Avatars and community icons.
for i in $(seq 1 40); do
  render -f lavfi -i "gradients=s=160x160:n=2:seed=$i" -frames:v 1 "media/icon$i.jpg"
done

# A video with sound, served as both HLS and MP4, and a silent loop that stands in for a GIF.
render -f lavfi -i "testsrc2=s=1280x720:r=30" -f lavfi -i "sine=frequency=440" -t 8 \
  -c:v libx264 -pix_fmt yuv420p -c:a aac -shortest media/video.mp4
render -i media/video.mp4 -c copy -f hls -hls_time 2 -hls_playlist_type vod media/hls/HLSPlaylist.m3u8
render -f lavfi -i "mandelbrot=s=640x640:r=25" -t 3 -c:v libx264 -pix_fmt yuv420p media/gif.mp4
render -ss 1 -i media/gif.mp4 -frames:v 1 media/gif_thumb.jpg
render -ss 2 -i media/video.mp4 -frames:v 1 media/video_thumb.jpg

echo "Sample media written to $(pwd)/media"
