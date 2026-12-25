# One minute of 64 husks standing still, five minutes of them casting, one minute with the camera in the middle, one minute still again
function scene:many
say LOAD still
schedule function scene:begin 1200t
schedule function scene:middle 7200t
schedule function scene:end 8400t
schedule function scene:over 9600t
