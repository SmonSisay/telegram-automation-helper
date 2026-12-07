//go:build windows

package main

import "syscall"

var consoleCB = syscall.NewCallback(func(ctrlType uintptr) uintptr {
	// 0 Ctrl+C, 1 Ctrl+Break, 2 close (window X), 5 logoff, 6 shutdown
	requestShutdown()
	return 1
})

func hookWindowClose() {
	k := syscall.NewLazyDLL("kernel32.dll")
	proc := k.NewProc("SetConsoleCtrlHandler")
	proc.Call(consoleCB, 1)
}
