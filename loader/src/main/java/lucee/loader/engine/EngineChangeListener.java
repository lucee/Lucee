/**
 *
 * Copyright (c) 2014, the Railo Company Ltd. All rights reserved.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either 
 * version 2.1 of the License, or (at your option) any later version.
 * 
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 * 
 * You should have received a copy of the GNU Lesser General Public 
 * License along with this library.  If not, see <http://www.gnu.org/licenses/>.
 * 
 **/
package lucee.loader.engine;

/**
 * Listener for Engine changes
 *
 * @deprecated LDEV-7016: Lucee is one jar, the engine is never replaced at runtime, so the listener is not called
 *             anymore, it only stays so existing implementations keep working
 */
@Deprecated
public interface EngineChangeListener {

	/**
	 * will be called when there is a change on the engine
	 * 
	 */
	public void onUpdate();
}